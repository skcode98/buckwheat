package com.danilkinkin.buckwheat.screenshotimport

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.graphics.RectF
import java.io.ByteArrayOutputStream
import com.google.mlkit.vision.text.Text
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

private suspend fun recognizeText(image: InputImage): String = orderedText(readBlocks(image))

private fun orderedText(result: Text): String {
    val lines = result.textBlocks.flatMap { it.lines }
    val positioned = lines.mapNotNull { line ->
        val box = line.boundingBox ?: return@mapNotNull null
        OcrLine(line.text, box.left, box.top, box.right, box.bottom)
    }
    return if (positioned.isNotEmpty() && positioned.size == lines.size) orderReceiptLines(positioned)
    else result.text.orEmpty()
}

// Use the very same oriented pixels for recognition and masking. Never
// re-open the URI to apply coordinates to a potentially different image.
suspend fun scanReceipt(
    context: Context,
    uri: Uri,
    allowRow: (String) -> Boolean,
): Pair<String, ByteArray?> = withContext(Dispatchers.IO) {
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > 3072) decoder.setTargetSize(
            maxOf(1, info.size.width * 3072 / longest), maxOf(1, info.size.height * 3072 / longest),
        )
    }
    try {
        // The native recognizer still owns the input until its task finishes.
        val result = withContext(kotlinx.coroutines.NonCancellable) {
            readBlocks(InputImage.fromBitmap(bitmap, 0))
        }
        val text = orderedText(result)
        val preview = try { maskedJpeg(bitmap, result, allowRow) } catch (_: Exception) { null }
        text to preview
    } finally {
        bitmap.recycle()
    }
}

private fun maskedJpeg(source: Bitmap, result: Text, allowRow: (String) -> Boolean): ByteArray? {
    val lines = result.textBlocks.flatMap { it.lines }
    if (lines.size !in 1..500) return null
    val boxes = lines.map { it.boundingBox ?: return null }
    val scale = minOf(1f, 1600f / maxOf(source.width, source.height))
    val output = Bitmap.createBitmap(
        maxOf(1, (source.width * scale).toInt()), maxOf(1, (source.height * scale).toInt()), Bitmap.Config.ARGB_8888,
    )
    try {
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)
        canvas.scale(scale, scale)
        var copied = false
        for ((index, line) in lines.withIndex()) {
            val box = boxes[index]
            val row = lines.indices.filter { other ->
                kotlin.math.abs(box.centerY() - boxes[other].centerY()) <= minOf(box.height(), boxes[other].height()) / 2
            }.sortedBy { boxes[it].left }.joinToString(" ") { lines[it].text }
            if (!allowRow(row)) continue
            for (word in line.elements) {
                val region = word.boundingBox ?: continue
                if (region.isEmpty || region.height() > source.height / 5 ||
                    region.width() > region.height() * 24 || !box.contains(region)) continue
                if (boxes.indices.any { it != index && Rect.intersects(region, boxes[it]) }) continue
                canvas.drawBitmap(source, region, RectF(region), null)
                copied = true
            }
        }
        if (!copied) return null
        return ByteArrayOutputStream().use { bytes ->
            if (output.compress(Bitmap.CompressFormat.JPEG, 90, bytes) && bytes.size() <= 2_000_000)
                bytes.toByteArray() else null
        }
    } finally {
        output.recycle()
    }
}

private suspend fun readBlocks(image: InputImage): Text = suspendCancellableCoroutine { cont ->
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    recognizer.process(image)
        .addOnSuccessListener { result ->
            recognizer.close()
            if (!cont.isActive) return@addOnSuccessListener
            cont.resume(result)
        }
        .addOnFailureListener { e ->
            if (cont.isActive) cont.resumeWithException(e)
            recognizer.close()
        }
}
