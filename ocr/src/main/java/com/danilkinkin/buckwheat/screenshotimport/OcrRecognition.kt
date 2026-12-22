package com.danilkinkin.buckwheat.screenshotimport

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.io.ByteArrayOutputStream
import android.graphics.ImageDecoder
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
    for (line in lines.sortedWith(compareBy<OcrLine> { it.top + it.bottom }.thenBy { it.left })) {
        val row = rows.lastOrNull()
        val anchor = row?.firstOrNull()
        if (row != null && anchor != null &&
            sameReceiptRow(anchor, line) &&
            row.none { it.left < line.right && line.left < it.right }
        ) {
            row.add(line)
        } else {
            rows.add(mutableListOf(line))
        }
    }
    return rows.joinToString("\n") { row ->
        row.sortedBy { it.left }.joinToString(" ") { it.text.trim() }.trim()
    }
}

private fun sameReceiptRow(anchor: OcrLine, candidate: OcrLine): Boolean {
    val anchorHeight = maxOf(1, anchor.bottom - anchor.top)
    val candidateHeight = maxOf(1, candidate.bottom - candidate.top)
    val centerDelta2 = kotlin.math.abs((candidate.top + candidate.bottom) - (anchor.top + anchor.bottom))
    val verticalOverlap = minOf(anchor.bottom, candidate.bottom) - maxOf(anchor.top, candidate.top)
    return centerDelta2 <= ((anchorHeight + candidateHeight) * 0.65).toInt() &&
        (verticalOverlap > 0 || centerDelta2 <= minOf(anchorHeight, candidateHeight))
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

// Serial recognition passes share a bounded decode. With maskImage the preview keeps
// only price crops; otherwise it is the bounded full receipt image.
suspend fun scanReceipt(
    context: Context,
    uri: Uri,
    allowRow: (String) -> Boolean,
    allowPrice: (String) -> Boolean,
    maskImage: Boolean = true,
): Triple<String, String, ByteArray?> = withContext(Dispatchers.IO) {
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
        val second = try {
            enhancedReading(bitmap)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            ""
        }
        val preview = try {
            if (maskImage) maskedJpeg(bitmap, result, allowRow, allowPrice) else boundedJpeg(bitmap)
        } catch (_: Exception) {
            null
        }
        Triple(text, second, preview)
    } finally {
        bitmap.recycle()
    }
}

private suspend fun enhancedReading(source: Bitmap): String {
    val longest = maxOf(source.width, source.height)
    val scale = minOf(2f, 2400f / longest)
    val enhanced = Bitmap.createBitmap(
        maxOf(1, (source.width * scale).toInt()), maxOf(1, (source.height * scale).toInt()),
        Bitmap.Config.ARGB_8888,
    )
    try {
        val filter = ColorMatrix().apply {
            setSaturation(0f)
            postConcat(ColorMatrix(floatArrayOf(
                1.45f, 0f, 0f, 0f, -55f,
                0f, 1.45f, 0f, 0f, -55f,
                0f, 0f, 1.45f, 0f, -55f,
                0f, 0f, 0f, 1f, 0f,
            )))
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(filter) }
        Canvas(enhanced).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, null, android.graphics.Rect(0, 0, width, height), paint)
        }
        return withContext(kotlinx.coroutines.NonCancellable) {
            recognizeText(InputImage.fromBitmap(enhanced, 0))
        }
    } finally {
        enhanced.recycle()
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

// Bounded full-image JPEG for the unmasked cloud path: same 1600px cap and
// 2 MB request limit as the masked preview, but no text is removed.
private fun boundedJpeg(source: Bitmap): ByteArray? {
    val scale = minOf(1f, 1600f / maxOf(source.width, source.height))
    val output = Bitmap.createBitmap(
        maxOf(1, (source.width * scale).toInt()),
        maxOf(1, (source.height * scale).toInt()),
        Bitmap.Config.ARGB_8888,
    )
    try {
        Canvas(output).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return ByteArrayOutputStream().use { bytes ->
            if (output.compress(Bitmap.CompressFormat.JPEG, 90, bytes) && bytes.size() <= 2_000_000)
                bytes.toByteArray() else null
        }
    } finally {
        output.recycle()
    }
}

private fun maskedJpeg(source: Bitmap, result: Text, allowRow: (String) -> Boolean, allowPrice: (String) -> Boolean): ByteArray? {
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
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        var copied = false
        for ((index, line) in lines.withIndex()) {
            val box = boxes[index]
            val row = lines.indices.filter { other ->
                kotlin.math.abs(box.centerY() - boxes[other].centerY()) <= minOf(box.height(), boxes[other].height()) / 2
            }.sortedBy { boxes[it].left }.joinToString(" ") { lines[it].text }
            if (!allowRow(row)) continue
            for (word in line.elements) {
                if (!allowPrice(word.text.trim())) continue
                val region = word.boundingBox ?: continue
                if (region.isEmpty || region.height() > source.height / 5 ||
                    region.width() !in region.height()..(region.height() * 12) || !box.contains(region)) continue
                if (boxes.indices.any { it != index && Rect.intersects(region, boxes[it]) }) continue
                // No names, surrounding pixels, logos or free-form labels. Paint only a fixed row role.
                val role = when {
                    Regex("""(?i)\b(subtotal|sub total)\b""").containsMatchIn(row) -> "SUBTOTAL"
                    Regex("""(?i)\b(total|paid)\b""").containsMatchIn(row) -> "TOTAL"
                    Regex("""(?i)\b(tax|gst|vat|cgst|sgst)\b""").containsMatchIn(row) -> "TAX"
                    Regex("""(?i)\b(discount|coupon)\b""").containsMatchIn(row) -> "DISCOUNT"
                    else -> "ITEM"
                }
                labelPaint.textSize = region.height() * 0.8f
                if (region.left > labelPaint.measureText(role) + 8f) {
                    canvas.drawText(role, 4f, region.bottom.toFloat(), labelPaint)
                }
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
