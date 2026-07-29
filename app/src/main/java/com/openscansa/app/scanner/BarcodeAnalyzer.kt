package com.openscansa.app.scanner

import com.openscansa.app.models.ScanResult
import com.openscansa.app.parser.BarcodeParser

class BarcodeAnalyzer {
    fun toResult(rawValue: String, format: String): ScanResult = BarcodeParser.parse(rawValue, format)
}
