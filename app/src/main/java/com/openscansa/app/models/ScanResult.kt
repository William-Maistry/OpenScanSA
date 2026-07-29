package com.openscansa.app.models

data class ScanResult(
    val rawValue: String,
    val displayValue: String,
    val format: String,
    val scannedAtMillis: Long = System.currentTimeMillis()
)
