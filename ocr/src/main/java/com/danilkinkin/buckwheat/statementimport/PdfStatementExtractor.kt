package com.danilkinkin.buckwheat.statementimport

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private data class Cell(val text: String, val x: Int, val y: Int, val height: Int)
data class PdfColumn(val text: String, val x: Int)

// Preserve blank cells (especially the unused debit or credit) across page breaks.
fun alignPdfColumns(rows: List<List<PdfColumn>>): List<List<String>> {
    val heading = Regex("""(?i)\b(date|debit|credit|amount|balance|description|withdrawal|deposit|narration|particulars)\b""")
    val anchors = rows.filter { it.size in 2..32 }.maxByOrNull { row ->
        val hits = row.count { heading.containsMatchIn(it.text) }
        (if (hits >= 2) hits * 100 else 0) + row.size
    }.orEmpty()
    return rows.map { row ->
        if (anchors.isEmpty()) row.map { it.text }
        else {
            val columns = MutableList(anchors.size) { "" }
            row.forEach { cell ->
                val i = anchors.indices.minBy { kotlin.math.abs(anchors[it].x - cell.x) }
                columns[i] = "${columns[i]} ${cell.text}".trim()
            }
            columns
        }
    }
}

suspend fun extractPdfTable(context: Context, uri: Uri): List<List<String>> =
    withContext(Dispatchers.IO) {
        val rows = mutableListOf<List<Cell>>()
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (pageIndex in 0 until renderer.pageCount) {
                    val page = renderer.openPage(pageIndex)
                    try {
                        val scale = minOf(2.5, 2600.0 / maxOf(page.width, page.height))
                        val width = (page.width * scale).toInt().coerceAtLeast(1)
                        val height = (page.height * scale).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        try {
                            // PdfRenderer does not clear the bitmap in DISPLAY mode: without
                            // this the page renders black-on-transparent and OCR sees nothing.
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            rows.addAll(recognizeRows(bitmap))
                            require(rows.size <= 50_000)
                        } finally {
                            bitmap.recycle()
                        }
                    } finally {
                        page.close()
                    }
                }
            }
        } ?: throw IllegalStateException("Unable to open selected PDF file")
        alignPdfColumns(rows.map { row -> row.map { PdfColumn(it.text, it.x) } })
    }

private suspend fun recognizeRows(bitmap: Bitmap): List<List<Cell>> =
    suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                val cells = result.textBlocks.flatMap { it.lines }.flatMap { line ->
                    val box = line.boundingBox ?: return@flatMap emptyList<Cell>()
                    // A single recognized line may span several bank columns. Split at
                    // table-sized gaps, retaining normal spaces within names and dates.
                    val words = line.elements.mapNotNull { word -> word.boundingBox?.let { word.text to it } }
                    fun cell(text: String, x: Int) = Cell(text, x * 10000 / bitmap.width, box.centerY(), box.height())
                    if (words.size < 2 || words.size != line.elements.size) {
                        return@flatMap listOf(cell(line.text, box.centerX()))
                    }
                    val parts = mutableListOf<Cell>()
                    var start = 0
                    for (end in 1..words.size) {
                        val right = words[end - 1].second.right
                        if (end == words.size || words[end].second.left - right > box.height() * 0.8) {
                            parts += cell(words.subList(start, end).joinToString(" ") { it.first },
                                (words[start].second.left + right) / 2)
                            start = end
                        }
                    }
                    parts
                }.sortedBy { it.y }
                // OCR often emits one vertical block per bank column. Reunite by baseline.
                val rows = mutableListOf<MutableList<Cell>>()
                for (cell in cells) {
                    val first = rows.lastOrNull()?.first()
                    if (first == null || cell.y - first.y > minOf(first.height, cell.height) / 2) {
                        rows.add(mutableListOf())
                    }
                    rows.last().add(cell)
                }
                if (cont.isActive) cont.resume(rows.map { row -> row.sortedBy { it.x } })
                recognizer.close()
            }
            .addOnFailureListener { e ->
                recognizer.close()
                if (cont.isActive) cont.resumeWithException(e)
            }
    }
