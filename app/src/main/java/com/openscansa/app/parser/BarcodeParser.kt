package com.openscansa.app.parser

import com.openscansa.app.models.ScanResult

object BarcodeParser {
    fun parse(rawValue: String, format: String): ScanResult {
        val display = rawValue.trim().replace(Regex("\\s+"), " ")
        return ScanResult(rawValue = rawValue, displayValue = display, format = format)
    }
}
