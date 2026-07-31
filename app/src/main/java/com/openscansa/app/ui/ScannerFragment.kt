package com.openscansa.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.google.android.material.snackbar.Snackbar
import com.openscansa.app.R
import com.openscansa.app.camera.BarcodeDebugDetection
import com.openscansa.app.camera.CameraScanner
import com.openscansa.app.databinding.FragmentScannerBinding
import com.openscansa.app.viewmodel.ScannerViewModel
import com.openscansa.app.viewmodel.SettingsViewModel

class ScannerFragment : Fragment() {
    private var _binding: FragmentScannerBinding? = null
    private val binding get() = requireNotNull(_binding)
    private val scannerViewModel: ScannerViewModel by activityViewModels()
    private val settingsViewModel: SettingsViewModel by activityViewModels()
    private var cameraScanner: CameraScanner? = null
    private var torchEnabled = false
    private var lastFrameTimeMs: Long = 0L
    private var lastDetectionTimeMs: Long = 0L
    private val requestCameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else showCameraPermissionMessage()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentScannerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.torchButton.setOnClickListener {
            torchEnabled = !torchEnabled
            cameraScanner?.setTorch(torchEnabled)
            binding.torchButton.text = getString(if (torchEnabled) R.string.torch_on else R.string.torch_off)
        }
        binding.clearButton.setOnClickListener {
            scannerViewModel.clearResult()
            binding.barcodeOverlay.clear()
            cameraScanner?.scanAgain()
        }
        scannerViewModel.latestScan.observe(viewLifecycleOwner) { result ->
            binding.resultCard.visibility = if (result == null) View.GONE else View.VISIBLE
            result?.let {
                binding.resultValue.text = it.rawValue
                binding.resultMeta.text = getString(R.string.scan_format, it.format)
            }
        }
        settingsViewModel.torchEnabled.observe(viewLifecycleOwner) { enabled ->
            torchEnabled = enabled
            binding.torchButton.text = getString(if (enabled) R.string.torch_on else R.string.torch_off)
            cameraScanner?.setTorch(enabled)
        }
    }

    override fun onResume() { super.onResume(); ensureCameraPermission() }

    private fun ensureCameraPermission() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else requestCameraPermission.launch(Manifest.permission.CAMERA)
    }

    private fun startCamera() {
        if (cameraScanner == null) cameraScanner = CameraScanner(requireContext().applicationContext)
        cameraScanner?.start(
            viewLifecycleOwner,
            binding.previewView,

            onBarcode = { value, format, _ ->
                requireActivity().runOnUiThread {
                    scannerViewModel.onBarcodeDetected(value, format)
                }
            },

            onFrameDetection = { detections ->
                val now = System.currentTimeMillis()
                // FPS calculation
                val fps = if (lastFrameTimeMs > 0) 1000f / (now - lastFrameTimeMs) else 0f
                lastFrameTimeMs = now

                binding.barcodeOverlay.showBarcodes(detections.mapNotNull(BarcodeDebugDetection::bounds))

                val detected = detections.any { it.rawValueLength > 0 }
                if (detected) lastDetectionTimeMs = now

                val debugText = if (now - lastDetectionTimeMs > 2000L) {
                    getString(R.string.no_barcode_detected) + "."
                } else {
                    val first = detections.firstOrNull()
                    buildString {
                        append("FPS: ")
                        append(String.format("%.1f", fps))
                        append("\nBarcodes: ")
                        append(detections.size)
                        append("\nFormat: ")
                        append(first?.format ?: "-")
                        append("\nRaw value length: ")
                        append(first?.rawValueLength ?: 0)
                        append("\nLast detection: ")
                        val ago = if (lastDetectionTimeMs == 0L) "-" else (now - lastDetectionTimeMs).toString() + "ms ago"
                        append(ago)
                    }
                }

                binding.debugOverlay.text = debugText
            },

            onNativeDebug = { text ->
                requireActivity().runOnUiThread {
                    binding.debugOverlay.text = text
                }
            }
        )
        cameraScanner?.setTorch(torchEnabled)
    }

    private fun showCameraPermissionMessage() {
        Snackbar.make(binding.root, R.string.camera_permission_required, Snackbar.LENGTH_INDEFINITE)
            .setAction(R.string.try_again) { ensureCameraPermission() }.show()
    }

    override fun onDestroyView() {
        cameraScanner?.stop()
        cameraScanner = null
        _binding = null
        super.onDestroyView()
    }

    private fun List<BarcodeDebugDetection>.toDebugText(): String {
        if (isEmpty()) return getString(R.string.no_barcode_detected)

        return buildString {
            append("Barcodes detected in current frame: ").append(size)
            this@toDebugText.forEachIndexed { index, barcode ->
                append("\n\nBarcode ").append(index + 1)
                append("\nFormat: ").append(barcode.format)
                append("\nRaw value length: ").append(barcode.rawValueLength)
            }
        }
    }
}
