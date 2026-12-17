package com.danilkinkin.buckwheat.screenshotimport

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// ML Kit OCR entry points, moved verbatim from ScreenshotSpendImport.kt (module
// split slice A) so the app module no longer compiles against ML Kit directly.
// Same package + signatures: callers in the app module are unchanged.

suspend fun recognizeTextFromUri(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val image = InputImage.fromFilePath(context, uri)
    recognizeText(image)
}

suspend fun recognizeTextFromBitmap(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
    val image = InputImage.fromBitmap(bitmap, 0)
    recognizeText(image)
}

data class OcrLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

// ML Kit often returns the names as one block and prices as a second block.
// Anchor each row to its first fragment so an unusually tall box cannot chain rows.
fun orderReceiptLines(lines: List<OcrLine>): String {
    val rows = mutableListOf<MutableList<OcrLine>>()
    for (line in lines.sortedBy { it.top + it.bottom }) {
        val row = rows.lastOrNull()
        val anchor = row?.firstOrNull()
        if (row != null && anchor != null &&
            kotlin.math.abs(line.top + line.bottom - anchor.top - anchor.bottom) <=
                minOf(line.bottom - line.top, anchor.bottom - anchor.top) &&
            row.none { it.left < line.right && line.left < it.right }
        ) {
            row.add(line)
        } else {
            rows.add(mutableListOf(line))
        }
    }
    return rows.joinToString("\n") { row -> row.sortedBy { it.left }.joinToString(" ") { it.text } }
}

private suspend fun recognizeText(image: InputImage): String = suspendCancellableCoroutine { cont ->
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    recognizer.process(image)
        .addOnSuccessListener { result ->
            recognizer.close()
            if (!cont.isActive) return@addOnSuccessListener
            val lines = result.textBlocks.flatMap { it.lines }
            val positioned = lines.mapNotNull { line ->
                val box = line.boundingBox ?: return@mapNotNull null
                OcrLine(line.text, box.left, box.top, box.right, box.bottom)
            }
            val text = if (positioned.isNotEmpty() && positioned.size == lines.size) {
                orderReceiptLines(positioned)
            } else result.text.orEmpty()
            cont.resume(text)
        }
        .addOnFailureListener { e ->
            if (cont.isActive) cont.resumeWithException(e)
            recognizer.close()
        }
}
