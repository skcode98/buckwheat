package com.danilkinkin.buckwheat.billbreakdown.ocr

import android.graphics.Bitmap
import android.net.Uri

// Seam over image decoding so the scanner can be tested with a fake bitmap.
interface ReceiptImagePreprocessor {
    suspend fun decode(uri: Uri): Bitmap?
    fun enhance(source: Bitmap): Bitmap
}
