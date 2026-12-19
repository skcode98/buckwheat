package com.danilkinkin.buckwheat.analytics.report

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DateFormat
import java.util.Date

/** Already-localized headings, so the writer stays free of resources. */
data class ReportLabels(
    val title: String,
    val budget: String,
    val spent: String,
    val remaining: String,
    val income: String,
    val categories: String,
)

/**
 * Draws a simple text report with Android's built-in PdfDocument - no extra dependency.
 * Content flows top to bottom and continues on a new page when it runs out of space.
 */
object PdfReportWriter {
    private const val PAGE_WIDTH = 595 // A4 at 72 dpi
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 40f

    fun write(target: OutputStream, report: PeriodReport, labels: ReportLabels) {
        val document = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        var pageNumber = 1
        var page = document.startPage(
            PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create(),
        )
        var canvas = page.canvas
        var y = MARGIN

        fun newPage() {
            document.finishPage(page)
            pageNumber++
            page = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create(),
            )
            canvas = page.canvas
            y = MARGIN
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > PAGE_HEIGHT - MARGIN) newPage()
        }

        fun line(text: String, size: Float = 12f, bold: Boolean = false, gap: Float = 8f) {
            ensureSpace(size + gap)
            paint.textSize = size
            paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            canvas.drawText(text, MARGIN, y + size, paint)
            y += size + gap
        }

        fun figureRow(label: String, value: String) {
            ensureSpace(18f)
            paint.textSize = 12f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText(label, MARGIN, y + 12f, paint)
            val right = PAGE_WIDTH - MARGIN - paint.measureText(value)
            canvas.drawText(value, right, y + 12f, paint)
            y += 18f
        }

        fun rule() {
            ensureSpace(10f)
            paint.strokeWidth = 0.8f
            canvas.drawLine(MARGIN, y + 4f, PAGE_WIDTH - MARGIN, y + 4f, paint)
            y += 12f
        }

        line(labels.title, size = 20f, bold = true, gap = 12f)
        val range = formatRange(report.start, report.end)
        if (range.isNotEmpty()) line(range, size = 12f, gap = 16f)

        line(labels.budget, size = 13f, bold = true, gap = 4f)
        figureRow(labels.budget, report.budget.money())
        figureRow(labels.spent, report.spent.money())
        figureRow(labels.remaining, report.remaining.money())
        figureRow(labels.income, report.income.money())

        if (report.categories.isNotEmpty()) {
            y += 8f
            rule()
            line(labels.categories, size = 13f, bold = true, gap = 8f)
            report.categories.forEach { category -> figureRow(category.name, category.total.money()) }
        }

        document.finishPage(page)
        document.writeTo(target)
        document.close()
    }

    private fun formatRange(start: Date?, end: Date?): String {
        val format = DateFormat.getDateInstance(DateFormat.MEDIUM)
        return when {
            start != null && end != null -> "${format.format(start)} - ${format.format(end)}"
            start != null -> format.format(start)
            end != null -> format.format(end)
            else -> ""
        }
    }

    private fun BigDecimal.money(): String = setScale(2, RoundingMode.HALF_UP).toPlainString()
}
