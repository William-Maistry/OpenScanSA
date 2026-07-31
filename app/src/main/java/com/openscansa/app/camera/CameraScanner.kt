package com.openscansa.app.camera

import android.content.Context
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.os.Looper
import android.util.Size
import android.view.Surface
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.camera.view.transform.CoordinateTransform
import androidx.camera.view.transform.ImageProxyTransformFactory
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.Result
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.PlanarYUVLuminanceSource
import android.util.Log
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors


import androidx.camera.camera2.interop.ExperimentalCamera2Interop
class CameraScanner(private val context: Context) {
    private var executor: ExecutorService? = null
    private var scanner: BarcodeScanner? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val imageProxyTransformFactory = ImageProxyTransformFactory()
    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private val zxingReader = MultiFormatReader()
    private val pdf417Hints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.PDF_417),
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.ALSO_INVERTED to true,
        DecodeHintType.PURE_BARCODE to false
    )
    private val qrHints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.ALSO_INVERTED to true,
        DecodeHintType.PURE_BARCODE to false
    )
    private val code128Hints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.CODE_128),
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.ALSO_INVERTED to true,
        DecodeHintType.PURE_BARCODE to false
    )
    @Volatile private var scanningPaused = false
    @Volatile private var processingFrame = false

    fun start(
        owner: LifecycleOwner,
        previewView: PreviewView,
        onBarcode: (String, String, RectF?) -> Unit,
        onFrameDetection: (List<BarcodeDebugDetection>) -> Unit,
        onNativeDebug: (String) -> Unit
    ) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            cameraProvider = provider
            executor?.shutdownNow()
            executor = Executors.newSingleThreadExecutor()
            scanner = BarcodeScanning.getClient(
                BarcodeScannerOptions.Builder()
                    .setBarcodeFormats(
                        Barcode.FORMAT_PDF417,
                        Barcode.FORMAT_QR_CODE,
                        Barcode.FORMAT_CODE_128
                    )
                    .build()
            )

            val targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0
            val preview = Preview.Builder()
                .setTargetRotation(targetRotation)
                .build()
                .also { it.surfaceProvider = previewView.surfaceProvider }

            val analysis = buildAnalysis(targetRotation)
            analysis.setAnalyzer(executor!!) { imageProxy ->

                Log.d("OpenScanSA", "Frame received")
                
                if (scanningPaused || processingFrame) {
                    imageProxy.close()
                    return@setAnalyzer
                }

                val mediaImage = imageProxy.image
                if (mediaImage == null) {
                    imageProxy.close()
                    return@setAnalyzer
                }

                processingFrame = true
                val frameStart = System.currentTimeMillis()

                // Try ZXing decode first with a full-frame PDF417 preflight before region detection.
                val width = imageProxy.width
                val height = imageProxy.height
                val rotation = imageProxy.imageInfo.rotationDegrees
                val zxingAttempted = true
                val mlKitAttempted = false

                val yData = extractYPlane(imageProxy)
                val (zxingData, zxingWidth, zxingHeight) = rotateYPlaneIfNeeded(yData, width, height, rotation)

                var zxingResult: Result? = null
                var zxingError: String? = null
                var zxingTime = 0L
                var zxingFormat = ""
                var zxingBounds = ""
                try {
                    val startZ = System.currentTimeMillis()

                    val nativeText =
                        tryDecodeWithCrops(
                            zxingData,
                            zxingWidth,
                            zxingHeight
                        )

                    mainHandler.post {
                        onNativeDebug(
                            """
                    Native Decoder
                    --------------
                    Resolution : ${zxingWidth} x ${zxingHeight}
                    Rotation   : $rotation
                    Result     : ${
                        if (nativeText.isNullOrBlank())
                            "NO PDF417 FOUND"
                        else
                            "SUCCESS"
                    }
                    Length     : ${nativeText?.length ?: 0}
                            """.trimIndent()
                        )
                    }

                    if (!nativeText.isNullOrBlank()) {
                        Log.d(TAG, "Native PDF417 decoder succeeded")

                        mainHandler.post {
                            onBarcode(
                                nativeText,
                                "PDF417",
                                null
                            )
                        }

                        processingFrame = false
                        imageProxy.close()
                        return@setAnalyzer
                    }
                    

                    zxingTime = System.currentTimeMillis() - startZ
                    if (zxingResult != null) {
                        zxingFormat = when (zxingResult.barcodeFormat) {
                            BarcodeFormat.PDF_417 -> "PDF417"
                            BarcodeFormat.QR_CODE -> "QR Code"
                            BarcodeFormat.CODE_128 -> "Code 128"
                            else -> zxingResult.barcodeFormat.name
                        }
                        zxingBounds = zxingResult.resultPoints?.joinToString(prefix = "[", postfix = "]") { point ->
                            "(${point.x.toInt()},${point.y.toInt()})"
                        } ?: ""
                    }
                } catch (e: Exception) {
                    zxingError = e.message ?: e.javaClass.simpleName
                    zxingTime = System.currentTimeMillis() - frameStart
                }

                if (zxingResult != null) {
                    Log.d(TAG, "Frame resolved - resolution=${width}x${height} rotation=${rotation} ZXingAttempted=$zxingAttempted MLKitAttempted=$mlKitAttempted ZXingResult=success format=$zxingFormat decodeMs=$zxingTime bounds=$zxingBounds")
                    val detection = BarcodeDebugDetection(bounds = null, format = zxingFormat, rawValueLength = zxingResult.text.length, displayValueLength = zxingResult.text.length, isRawNull = false, processingTimeMs = zxingTime, timestampMs = frameStart)
                    mainHandler.post { onFrameDetection(listOf(detection)) }
                    mainHandler.post { onBarcode(zxingResult.text, zxingFormat, null) }
                    processingFrame = false
                    imageProxy.close()
                    return@setAnalyzer
                } else {
                    Log.d(TAG, "Frame resolved - resolution=${width}x${height} rotation=${rotation} ZXingAttempted=$zxingAttempted MLKitAttempted=$mlKitAttempted ZXingResult=none error=$zxingError decodeMs=$zxingTime")
                }

                // If ZXing didn't find anything, fall back to ML Kit as before
                val image = InputImage.fromMediaImage(mediaImage, rotation)
                scanner?.process(image)
                    ?.addOnSuccessListener { codes ->
                        val frameProcessingTime = System.currentTimeMillis() - frameStart
                        val debugDetections = codes.map { code ->
                            BarcodeDebugDetection(
                                bounds = code.boundingBox?.let { boundingBox ->
                                    previewView.outputTransform?.let { previewTransform ->
                                        RectF(boundingBox).also { rect ->
                                            CoordinateTransform(
                                                imageProxyTransformFactory.getOutputTransform(imageProxy),
                                                previewTransform
                                            ).mapRect(rect)
                                        }
                                    }
                                },
                                format = formatName(code.format),
                                rawValueLength = code.rawValue?.length ?: 0,
                                displayValueLength = code.displayValue?.length ?: 0,
                                isRawNull = code.rawValue == null,
                                processingTimeMs = frameProcessingTime,
                                timestampMs = frameStart
                            )
                        }

                        // Log per-frame details
                        try {
                            val anyDetected = codes.isNotEmpty()
                            val formats = codes.joinToString { formatName(it.format) }
                            val boxes = codes.mapNotNull { code ->
                                code.boundingBox?.let { "(${it.left},${it.top},${it.right},${it.bottom})" }
                            }
                            if (anyDetected) {
                                Log.d(TAG, "Frame resolved - resolution=${width}x${height} rotation=${rotation} ZXingAttempted=$zxingAttempted MLKitAttempted=true MLKitResult=success count=${codes.size} formats=$formats boxes=${boxes.joinToString()} decodeMs=${frameProcessingTime}")
                            } else {
                                Log.d(TAG, "Frame resolved - resolution=${width}x${height} rotation=${rotation} ZXingAttempted=$zxingAttempted MLKitAttempted=true MLKitResult=none count=0 no barcode detected decodeMs=${frameProcessingTime}")
                            }
                            codes.forEachIndexed { idx, code ->
                                Log.d(TAG, "MLKit Barcode[$idx]: format=${formatName(code.format)} rawLen=${code.rawValue?.length ?: 0} displayLen=${code.displayValue?.length ?: 0} rawNull=${code.rawValue == null} box=${code.boundingBox}")
                            }
                        } catch (_: Exception) {}

                        mainHandler.post {
                            onFrameDetection(debugDetections)
                        }
                        codes.firstOrNull { !it.rawValue.isNullOrBlank() }?.let { code ->
                            mainHandler.post {
                                onBarcode(
                                    code.rawValue.orEmpty(),
                                    formatName(code.format),
                                    debugDetections[codes.indexOf(code)].bounds
                                )
                            }
                        }
                    }
                    ?.addOnFailureListener {
                        // Skip frame without surfacing a scanner error to keep the stream continuous.
                    }
                    ?.addOnCompleteListener {
                        processingFrame = false
                        imageProxy.close()
                    }
            }

            provider.unbindAll()
            camera = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
        }, ContextCompat.getMainExecutor(context))
    }

    fun scanAgain() { scanningPaused = false }

    fun setTorch(enabled: Boolean) { camera?.cameraControl?.enableTorch(enabled) }

    fun stop() {
        mainHandler.removeCallbacksAndMessages(null)
        scanningPaused = true
        cameraProvider?.unbindAll()
        camera = null
        scanner?.close()
        scanner = null
        executor?.shutdownNow()
        executor = null
    }

    private fun buildAnalysis(targetRotation: Int): ImageAnalysis {
        val candidates = listOf(
            Size(1080, 1920),
            Size(720, 1280),
            Size(720, 960),
            Size(480, 640)
        )

        for (candidate in candidates) {
            val builder = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setTargetResolution(candidate)
                .setTargetRotation(targetRotation)

            configureContinuousCaptureRequestOptions(builder)

            try {
                return builder.build()
            } catch (_: IllegalArgumentException) {
                // Fall back to the next supported size.
            }
        }

        val fallbackBuilder = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setTargetRotation(targetRotation)
            .setTargetResolution(Size(480, 640))
        configureContinuousCaptureRequestOptions(fallbackBuilder)
        return fallbackBuilder.build()
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun configureContinuousCaptureRequestOptions(builder: ImageAnalysis.Builder) {
        val extender = Camera2Interop.Extender(builder)
        extender.setCaptureRequestOption(
            CaptureRequest.CONTROL_AF_MODE,
            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
        )
        extender.setCaptureRequestOption(
            CaptureRequest.CONTROL_AE_MODE,
            CaptureRequest.CONTROL_AE_MODE_ON
        )
        extender.setCaptureRequestOption(
            CaptureRequest.CONTROL_AWB_MODE,
            CaptureRequest.CONTROL_AWB_MODE_AUTO
        )
    }

    private fun formatName(format: Int): String = when (format) {
        Barcode.FORMAT_PDF417 -> "PDF417"
        Barcode.FORMAT_QR_CODE -> "QR Code"
        Barcode.FORMAT_CODE_128 -> "Code 128"
        Barcode.FORMAT_AZTEC -> "Aztec"
        Barcode.FORMAT_CODABAR -> "Codabar"
        Barcode.FORMAT_CODE_39 -> "Code 39"
        Barcode.FORMAT_CODE_93 -> "Code 93"
        Barcode.FORMAT_DATA_MATRIX -> "Data Matrix"
        Barcode.FORMAT_EAN_8 -> "EAN-8"
        Barcode.FORMAT_EAN_13 -> "EAN-13"
        Barcode.FORMAT_ITF -> "ITF"
        Barcode.FORMAT_UPC_A -> "UPC-A"
        Barcode.FORMAT_UPC_E -> "UPC-E"
        else -> "Unknown"
    }

    private fun tryDecodeEntireFrame(
        yData: ByteArray,
        width: Int,
        height: Int
    ): String? {

        return NativeScanner.decodePDF417(
            yData,
            width,
            height
        )

    }

    private fun tryDecodeWithCrops(
        yData: ByteArray,
        width: Int,
        height: Int
    ): String? {

        val crops = listOf(
            Pair(0.00f, 0.55f),
            Pair(0.10f, 0.60f),
            Pair(0.20f, 0.70f)
        )

        for ((start, portion) in crops) {

            val top = (height * start).toInt()

            val cropHeight = (height * portion).toInt()

            val rect = Rect(
                0,
                top,
                width,
                minOf(height, top + cropHeight)
            )

            val cropped = cropYRegion(
                yData,
                width,
                height,
                rect
            )

            val result = NativeScanner.decodePDF417(
                cropped,
                rect.width(),
                rect.height()
            )

            if (!result.isNullOrBlank())
                return result
        }

        return null
    }

    private fun tryDecodeWithHints(
        reader: MultiFormatReader,
        yData: ByteArray,
        width: Int,
        height: Int,
        hints: Map<DecodeHintType, Any>
    ): Result? {
        return try {
            val source = PlanarYUVLuminanceSource(yData, width, height, 0, 0, width, height, false)
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            reader.reset()
            reader.decode(bitmap, hints)
        } catch (_: NotFoundException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private companion object {
        const val SCAN_PAUSE_MS = 2_000L
        const val TAG = "OpenScanSA"
    }
}

data class BarcodeDebugDetection(
    val bounds: RectF?,
    val format: String,
    val rawValueLength: Int,
    val displayValueLength: Int = 0,
    val isRawNull: Boolean = false,
    val processingTimeMs: Long = 0,
    val timestampMs: Long = 0
)

private fun extractYPlane(imageProxy: androidx.camera.core.ImageProxy): ByteArray {
    val image = imageProxy.image ?: return ByteArray(0)
    val yPlane = image.planes[0]
    val width = imageProxy.width
    val height = imageProxy.height
    val rowStride = yPlane.rowStride
    val buffer = yPlane.buffer.duplicate()
    val yData = ByteArray(width * height)

    if (rowStride == width) {
        buffer.get(yData)
        return yData
    }

    for (row in 0 until height) {
        buffer.position(row * rowStride)
        buffer.get(yData, row * width, width)
    }
    return yData
}

private fun rotateYPlaneIfNeeded(yData: ByteArray, width: Int, height: Int, rotation: Int): Triple<ByteArray, Int, Int> {
    return when (rotation) {
        90 -> {
            val rotated = ByteArray(yData.size)
            for (row in 0 until height) {
                for (col in 0 until width) {
                    rotated[col * height + (height - row - 1)] = yData[row * width + col]
                }
            }
            Triple(rotated, height, width)
        }
        180 -> {
            val rotated = ByteArray(yData.size)
            for (i in yData.indices) {
                rotated[yData.size - 1 - i] = yData[i]
            }
            Triple(rotated, width, height)
        }
        270 -> {
            val rotated = ByteArray(yData.size)
            for (row in 0 until height) {
                for (col in 0 until width) {
                    rotated[(width - col - 1) * height + row] = yData[row * width + col]
                }
            }
            Triple(rotated, height, width)
        }
        else -> Triple(yData, width, height)
    }
}

private fun detectBarcodeRegions(yData: ByteArray, width: Int, height: Int): List<Rect> {
    val regions = mutableListOf<Rect>()
    val blockSize = 32
    for (row in 0 until height step blockSize) {
        for (col in 0 until width step blockSize) {
            var sum = 0
            for (y in 0 until blockSize) {
                val r = row + y
                if (r >= height) break
                val offset = r * width + col
                for (x in 0 until blockSize) {
                    val c = col + x
                    if (c >= width) break
                    sum += yData[offset + x].toInt() and 0xFF
                }
            }
            val mean = sum / (blockSize * blockSize)
            if (mean in 30..220) {
                val left = col
                val top = row
                val right = minOf(width, col + blockSize)
                val bottom = minOf(height, row + blockSize)
                regions.add(Rect(left, top, right, bottom))
            }
        }
    }
    return regions.ifEmpty { listOf(Rect(0, 0, width, height)) }
}

private fun cropYRegion(yData: ByteArray, width: Int, height: Int, region: Rect): ByteArray {
    val cropped = ByteArray(region.width() * region.height())
    for (row in 0 until region.height()) {
        val srcPos = (region.top + row) * width + region.left
        val dstPos = row * region.width()
        System.arraycopy(yData, srcPos, cropped, dstPos, region.width())
    }
    return cropped
}

private fun enhanceContrast(yData: ByteArray): ByteArray {
    var min = 255
    var max = 0
    for (byte in yData) {
        val v = byte.toInt() and 0xFF
        min = minOf(min, v)
        max = maxOf(max, v)
    }
    val contrast = max - min
    if (contrast <= 0) return yData
    val result = ByteArray(yData.size)
    for (i in yData.indices) {
        val normalized = ((yData[i].toInt() and 0xFF) - min) * 255 / contrast
        result[i] = normalized.coerceIn(0, 255).toByte()
    }
    return result
}

private fun upscaleYPlane(yData: ByteArray, width: Int, height: Int, scale: Int): ByteArray {
    val scaledWidth = width * scale
    val scaledHeight = height * scale
    val scaled = ByteArray(scaledWidth * scaledHeight)
    for (row in 0 until scaledHeight) {
        val srcRow = row / scale
        for (col in 0 until scaledWidth) {
            scaled[row * scaledWidth + col] = yData[srcRow * width + (col / scale)]
        }
    }
    return scaled
}
