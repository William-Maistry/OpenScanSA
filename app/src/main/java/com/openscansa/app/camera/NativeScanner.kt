package com.openscansa.app.camera

object NativeScanner {

    init {
        System.loadLibrary("native-scanner")
    }

    external fun decodePDF417(
        image: ByteArray,
        width: Int,
        height: Int
    ): String?
}