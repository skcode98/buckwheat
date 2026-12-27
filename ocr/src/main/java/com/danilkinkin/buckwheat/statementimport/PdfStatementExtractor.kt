package com.danilkinkin.buckwheat.statementimport

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private data class Cell(val text: String, val x: Int, val y: Int, val height: Int)
data class PdfColumn(val text: String, val x: Int)

// Preserve blank cells (especially the unused debit or credit) across page breaks.
fun alignPdfColumns(rows: List<List<PdfColumn>>): List<List<String>> {
    val heading = Regex("""(?i)\b(date|debit|credit|amount|balance|description|withdrawal|deposit|narration|particulars)\b""")
    val date = Regex("""\b(?:\d{1,4}[/.-](?:\d{1,2}|[a-zA-Z]{3})[/.-]\d{2,4}|\d{1,2} [a-zA-Z]{3} \d{4})\b""")
    val spaced = Regex("""(?<=\d)\s*([/.-])\s*(?=\d)""")
    val prepared = mutableListOf<List<PdfColumn>>()
    var index = 0
    while (index < rows.size) {
        val row = rows[index++]
        val next = rows.getOrNull(index)
        // ICICI prints "Transaction / Date" and "Transaction / Remarks" on two baselines.
        if (next != null && row.size in 3..32 && next.isNotEmpty() &&
            row.any { it.text.contains("transaction", true) || heading.containsMatchIn(it.text) } &&
            next.all { it.text.none(Char::isDigit) } &&
            next.any { it.text.trim().equals("Date", true) || it.text.contains("Remarks", true) }
        ) {
            val joined = row.toMutableList()
            for (part in next) {
                val i = row.indices.minBy { kotlin.math.abs(row[it].x - part.x) }
                joined[i] = joined[i].copy(text = joined[i].text + " " + part.text)
            }
            prepared += joined
            index++
        } else prepared += row
    }
    val anchors = prepared.filter { it.size in 2..32 }.maxByOrNull { row ->
        val hits = row.count { heading.containsMatchIn(it.text) }
        (if (hits >= 2) hits * 100 else 0) + row.size
    }.orEmpty()
    val aligned = prepared.map { row ->
        if (anchors.isEmpty()) row.map { it.text }
        else {
            val columns = MutableList(anchors.size) { "" }
            row.forEach { cell ->
                val i = anchors.indices.minBy { kotlin.math.abs(anchors[it].x - cell.x) }
                val text = if (anchors[i].text.contains("date", true)) cell.text.replace(spaced, "$1") else cell.text
                columns[i] = "${columns[i]} $text".trim()
            }
            columns
        }
    }
    val dates = anchors.indices.filter { anchors[it].text.contains("date", true) }
    val amounts = anchors.indices.filter { anchors[it].text.contains(Regex("withdraw|deposit|debit|credit", RegexOption.IGNORE_CASE)) }
    val balance = anchors.indexOfFirst { it.text.contains("balance", true) }
    if (dates.isEmpty() || amounts.size != 2 || balance < 0) return aligned
    val result = mutableListOf<List<String>>()
    for (row in aligned) {
        val last = result.lastOrNull()
        // Join only complementary fragments. Never combine two dates or two amounts.
        if (last != null && dates.any { date.containsMatchIn(last[it]) } &&
            dates.all { row[it].isBlank() } && amounts.all { last[it].isBlank() } &&
            last[balance].isBlank() && row[balance].any(Char::isDigit) &&
            amounts.any { row[it].any(Char::isDigit) }
        ) {
            result[result.lastIndex] = row.indices.map { "${last[it]} ${row[it]}".trim() }
        } else result += row
    }
    return result
}

data class PdfStatement(val table: List<List<String>>, val lines: List<String>)

suspend fun extractPdfTable(context: Context, uri: Uri, progress: (Int, Int) -> Unit): PdfStatement =
    withContext(Dispatchers.IO) {
        val rows = mutableListOf<List<Cell>>()
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (pageIndex in 0 until renderer.pageCount) {
                    ensureActive()
                    progress(pageIndex + 1, renderer.pageCount)
                    val page = renderer.openPage(pageIndex)
                    try {
                        val embedded = if (android.os.Build.VERSION.SDK_INT >= 35) {
                            try {
                                val cells = page.textContents.mapNotNull { part ->
                                    val box = part.bounds.singleOrNull() ?: return@mapNotNull null
                                    val text = part.text.trim()
                                    if (text.isEmpty() || '\n' in text) return@mapNotNull null
                                    Cell(text, (box.centerX() * 10000 / page.width).toInt(),
                                        (box.centerY() * 10).toInt(), (box.height() * 10).toInt())
                                }
                                groupRows(cells)
                            } catch (_: RuntimeException) { emptyList() }
                        } else emptyList()
                        // Some PDFs expose just one text block for the entire page. OCR those.
                        if (embedded.any { row -> row.count { it.text.contains(Regex("(?i)withdraw|deposit|debit|credit|balance")) } >= 3 }
                            && embedded.count { row -> row.size >= 4 && row.any { it.text.matches(Regex("""\d{1,2}[/.-]\d{1,2}[/.-]\d{2,4}""")) } } >= 2
                        ) {
                            rows.addAll(embedded)
                            require(rows.size <= 50_000)
                            continue
                        }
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
        ensureActive()
        PdfStatement(alignPdfColumns(rows.map { row -> row.map { PdfColumn(it.text, it.x) } }),
            rows.map { row -> row.joinToString(" ") { it.text } })
    }

private fun groupRows(cells: List<Cell>): List<List<Cell>> {
    val rows = mutableListOf<MutableList<Cell>>()
    for (cell in cells.sortedBy { it.y }) {
        val first = rows.lastOrNull()?.first()
        if (first == null || cell.y - first.y > minOf(first.height, cell.height) * 0.65) {
            rows.add(mutableListOf())
        }
        rows.last().add(cell)
    }
    return rows.map { row -> row.sortedBy { it.x } }
}

// Finish the current ML Kit task before recycling its input, even when the user cancels.
private suspend fun recognizeRows(bitmap: Bitmap): List<List<Cell>> =
    suspendCoroutine { cont ->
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
                }
                cont.resume(groupRows(cells))
                recognizer.close()
            }
            .addOnFailureListener { e ->
                recognizer.close()
                cont.resumeWithException(e)
            }
    }
