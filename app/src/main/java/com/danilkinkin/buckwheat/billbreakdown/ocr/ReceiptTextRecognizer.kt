package com.danilkinkin.buckwheat.billbreakdown.ocr

import android.content.Context
import android.graphics.Bitmap
import com.danilkinkin.buckwheat.screenshotimport.OcrDocument
import com.danilkinkin.buckwheat.screenshotimport.recognizeDocumentFromBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

// Seam over ML Kit so bill parsing tests can inject a fake document.
fun interface ReceiptTextRecognizer {
    suspend fun recognize(bitmap: Bitmap): OcrDocument
}

class MlKitReceiptTextRecognizer @Inject constructor(
    @ApplicationContext private val context: Context,
) : ReceiptTextRecognizer {
    override suspend fun recognize(bitmap: Bitmap): OcrDocument = recognizeDocumentFromBitmap(bitmap)
}
