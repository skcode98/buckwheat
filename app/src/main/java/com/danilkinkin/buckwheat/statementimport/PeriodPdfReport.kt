package com.danilkinkin.buckwheat.statementimport

import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.io.OutputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Minimal pure-Kotlin PDF writer for period reports (PDF 1.4, standard Helvetica fonts,
// no embedding). Deliberately avoids android.graphics.pdf.PdfDocument so report
// generation is identical on every API level and unit-testable on the JVM. Text is
// WinAnsi-sanitized: currency glyphs become codes (₹ -> Rs.) and anything else
// non-ASCII becomes '?'.
object PeriodPdfReport {

    // Seven fixed heading/separator lines plus one line per category and transaction.
    fun pageCount(report: PeriodReportData): Int =
        (7 + report.categories.size + report.transactions.size + LINES_PER_PAGE - 1) / LINES_PER_PAGE

    fun buildPeriodPdf(report: PeriodReportData, selected: (Int) -> Boolean = { true }): ByteArray {
        val pages = buildLines(report).chunked(LINES_PER_PAGE).filterIndexed { index, _ -> selected(index) }
        return MinimalPdf.build(pages)
    }

    fun writePeriodPdf(report: PeriodReportData, out: OutputStream) {
        out.write(buildPeriodPdf(report))
        out.flush()
    }

    private const val LINES_PER_PAGE = 50

    private data class PdfLine(val text: String, val bold: Boolean = false, val size: Int = 10)

    private fun buildLines(report: PeriodReportData): List<PdfLine> {
        val dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)
        fun dateText(date: java.util.Date): String =
            date.toInstant().atZone(ZoneId.systemDefault()).format(dateFormat)

        fun amount(value: BigDecimal): String =
            value.setScale(2, RoundingMode.HALF_EVEN).toPlainString()

        val lines = mutableListOf<PdfLine>()
        lines += PdfLine(report.title, bold = true, size = 16)
        lines += PdfLine(
            "Period: ${dateText(report.periodStart)} - ${dateText(report.periodEnd)}" +
                "   Currency: ${report.currencyCode}",
        )
        lines += PdfLine(
            "Budget: ${amount(report.budget)}   " +
                "Total spent: ${amount(report.totalSpent)}   " +
                "Total income: ${amount(report.totalIncome)}",
        )
        lines += PdfLine("")
        lines += PdfLine("Category totals:", bold = true)
        report.categories.forEach { category ->
            lines += PdfLine("  ${category.name}: ${amount(category.total)}")
        }
        lines += PdfLine("")
        lines += PdfLine("Transactions:", bold = true)
        report.transactions.forEach { tx ->
            val signed = if (tx.type == TransactionType.INCOME) {
                amount(tx.amount)
            } else {
                "-" + amount(tx.amount)
            }
            val parts = listOfNotNull(
                dateText(tx.date),
                tx.comment.takeIf { it.isNotBlank() },
                tx.categoryName,
                tx.accountName?.let { "[$it]" },
            )
            lines += PdfLine("${parts.joinToString(" | ")}  $signed")
        }
        return lines.map { it.copy(text = sanitize(it.text)) }
    }

    // Only printable ASCII survives into the PDF literal strings (before escaping);
    // common currency glyphs keep their meaning as codes.
    internal fun sanitize(text: String): String = buildString {
        for (ch in text) {
            when (ch) {
                '₹' -> append("Rs.")
                '€' -> append("EUR ")
                '£' -> append("GBP ")
                '·' -> append('-')
                else -> append(if (ch.code in 32..126 || ch == '\t') ch else '?')
            }
        }
    }

    private fun escapePdf(text: String): String = buildString {
        for (ch in text) {
            when (ch) {
                '\\' -> append("\\\\")
                '(' -> append("\\(")
                ')' -> append("\\)")
                else -> append(ch)
            }
        }
    }

    private object MinimalPdf {
        fun build(pages: List<List<PdfLine>>): ByteArray {
            val pageCount = pages.size.coerceAtLeast(1)
            // Object layout: 1 catalog, 2 pages, 3 font regular, 4 font bold,
            // then per page: page object, content object.
            fun pageObject(index: Int) = 5 + index * 2
            fun contentObject(index: Int) = 6 + index * 2
            val objectCount = 4 + pageCount * 2

            val objects = mutableListOf<String>()
            val kids = (0 until pageCount).joinToString(" ") { "${pageObject(it)} 0 R" }
            objects += "<< /Type /Catalog /Pages 2 0 R >>"
            objects += "<< /Type /Pages /Kids [$kids] /Count $pageCount >>"
            objects += "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"
            objects += "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>"
            for (index in 0 until pageCount) {
                objects += "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " +
                    "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> " +
                    "/Contents ${contentObject(index)} 0 R >>"
                val stream = buildString {
                    var y = 800f
                    val pageLines = pages.getOrElse(index) { emptyList() }
                    for (line in pageLines) {
                        val font = if (line.bold) "/F2" else "/F1"
                        append("BT $font ${line.size} Tf 1 0 0 1 36 ${"%.1f".format(Locale.ROOT, y)} Tm ")
                        append("(${escapePdf(line.text)}) Tj ET\n")
                        y -= lineHeight(line)
                    }
                }
                objects += "<< /Length ${stream.toByteArray(Charsets.ISO_8859_1).size} >>\nstream\n$stream\nendstream"
            }

            val out = StringBuilder()
            out.append("%PDF-1.4\n")
            val offsets = mutableListOf<Int>()
            objects.forEachIndexed { index, body ->
                offsets += out.length
                out.append("${index + 1} 0 obj\n$body\nendobj\n")
            }
            val xrefStart = out.length
            out.append("xref\n0 ${objectCount + 1}\n")
            out.append("0000000000 65535 f \n")
            offsets.forEach { offset ->
                out.append(offset.toString().padStart(10, '0')).append(" 00000 n \n")
            }
            out.append("trailer\n<< /Size ${objectCount + 1} /Root 1 0 R >>\n")
            out.append("startxref\n$xrefStart\n%%EOF\n")
            return out.toString().toByteArray(Charsets.ISO_8859_1)
        }

        private fun lineHeight(line: PdfLine): Float = when {
            line.size >= 16 -> 22f
            line.bold -> 16f
            else -> 14f
        }
    }
}
