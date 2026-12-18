package com.danilkinkin.buckwheat.screenshotimport

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Structured OCR output: text lines with their bounding boxes. Bill parsing uses
// the geometry to pair an item name with the amount on the same row, which flat
// text cannot do reliably. Kept in its own file so OcrRecognition.kt stays untouched.
data class OcrDocument(val lines: List<OcrLine>) {
    val flatText: String get() = lines.joinToString("\n") { it.text }
}

suspend fun recognizeDocumentFromBitmap(bitmap: Bitmap): OcrDocument = withContext(Dispatchers.IO) {
    val image = InputImage.fromBitmap(bitmap, 0)
    val result = suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(image)
            .addOnSuccessListener { text ->
                recognizer.close()
                if (cont.isActive) cont.resume(text)
            }
            .addOnFailureListener { e ->
                recognizer.close()
                if (cont.isActive) cont.resumeWithException(e)
            }
    }
    OcrDocument(
        result.textBlocks
            .flatMap { it.lines }
            .mapNotNull { line ->
                val box = line.boundingBox ?: return@mapNotNull null
                OcrLine(line.text, box.left, box.top, box.right, box.bottom)
            },
    )
}
