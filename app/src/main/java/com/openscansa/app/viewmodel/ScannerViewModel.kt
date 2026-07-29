package com.openscansa.app.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.openscansa.app.models.ScanResult
import com.openscansa.app.scanner.BarcodeAnalyzer

class ScannerViewModel : ViewModel() {
    private val analyzer = BarcodeAnalyzer()
    private val _latestScan = MutableLiveData<ScanResult?>()
    val latestScan: LiveData<ScanResult?> = _latestScan
    private var lastRawValue = ""
    private var lastScanMillis = 0L

    fun onBarcodeDetected(rawValue: String, format: String) {
        val now = System.currentTimeMillis()
        if (rawValue == lastRawValue && now - lastScanMillis < DUPLICATE_WINDOW_MS) return
        lastRawValue = rawValue
        lastScanMillis = now
        _latestScan.value = analyzer.toResult(rawValue, format)
    }

    fun clearResult() { _latestScan.value = null }

    private companion object { const val DUPLICATE_WINDOW_MS = 1_500L }
}
