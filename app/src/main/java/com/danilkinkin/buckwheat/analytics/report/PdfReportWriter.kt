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
    val currency: String = "",
    val includeBudget: Boolean = true,
    val timeline: String = "",
)

/**
 * Draws a paginated spending report with Android's built-in PdfDocument - no extra dependency.
 * Content flows top to bottom and continues on a new page when it runs out of space.
 */
object PdfReportWriter {
    private const val PAGE_WIDTH = 595 // A4 at 72 dpi
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 40f

    private const val ROWS = 15
    internal fun pageCount(report: PeriodReport) = maxOf(1, (report.categories.size + ROWS - 1) / ROWS)

    fun write(
        target: OutputStream,
        report: PeriodReport,
        labels: ReportLabels,
        selected: (Int) -> Boolean = { true },
    ) {
        val document = PdfDocument()
        try {
            render(document, report, labels, selected)
            document.writeTo(target)
        } finally {
            document.close()
        }
    }

    private fun render(
        document: PdfDocument,
        report: PeriodReport,
        labels: ReportLabels,
        selected: (Int) -> Boolean,
    ) {
        val ink = Color.rgb(26, 47, 60)
        val accent = Color.rgb(13, 111, 100)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val count = pageCount(report)
        for (index in 0 until count) {
            if (!selected(index)) continue
            val page = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, index + 1).create(),
            )
            val canvas = page.canvas
            try {
                fun text(value: String, y: Float, size: Float, right: Boolean = false, color: Int = ink) {
                    paint.color = color
                    paint.textSize = size
                    paint.typeface = if (size >= 14f) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    paint.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
                    canvas.drawText(value, if (right) PAGE_WIDTH - MARGIN else MARGIN, y, paint)
                }
                fun row(label: String, amount: BigDecimal, y: Float, size: Float = 12f) {
                    val value = "${labels.currency} ${amount.money()}".trim()
                    text(value, y, size, true)
                    val width = PAGE_WIDTH - 2 * MARGIN - paint.measureText(value) - 12f
                    val end = if (paint.measureText(label) <= width) label.length
                        else paint.breakText(label, true, (width - paint.measureText("…")).coerceAtLeast(0f), null)
                    text(if (end < label.length) label.take(end) + "…" else label, y, size)
                }
                paint.color = ink
                canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 106f, paint)
                text(labels.title, 56f, 22f, color = Color.WHITE)
                text(formatRange(report.start, report.end), 82f, 12f, color = Color.WHITE)
                text("${index + 1} / $count", 82f, 11f, true, Color.WHITE)
                row(labels.spent, report.spent, 146f, 18f)
                row(labels.income, report.income, 174f)
                if (labels.includeBudget) {
                    row(labels.budget, report.budget, 198f)
                    row(labels.remaining, report.remaining, 222f)
                }
                var top = if (labels.includeBudget) 262f else 214f
                val peak = report.timeline.maxOrNull() ?: BigDecimal.ZERO
                if (peak.signum() > 0 && labels.timeline.isNotBlank()) {
                    text(labels.timeline, top - 12f, 11f, color = accent)
                    val step = (PAGE_WIDTH - 2 * MARGIN) / report.timeline.size
                    report.timeline.forEachIndexed { bin, value ->
                        val left = MARGIN + step * bin
                        val height = value.divide(peak, 5, RoundingMode.HALF_UP).toFloat() * 36f
                        paint.color = Color.rgb(233, 242, 241)
                        canvas.drawRect(left, top, left + step - 2, top + 36, paint)
                        paint.color = accent
                        canvas.drawRect(left, top + 36 - height, left + step - 2, top + 36, paint)
                    }
                    top += 62f
                }
                if (report.categories.isNotEmpty()) text(labels.categories, top, 15f, color = accent)
                report.categories.drop(index * ROWS).take(ROWS).forEachIndexed { i, category ->
                    val y = top + 32f * (i + 1)
                    row(category.name, category.total, y)
                    if (report.spent.signum() > 0) {
                        val share = category.total.divide(report.spent, 5, RoundingMode.HALF_UP).toFloat()
                        paint.color = accent
                        val barWidth = (PAGE_WIDTH - 2 * MARGIN) * share.coerceIn(0f, 1f)
                        canvas.drawRect(MARGIN, y + 6, MARGIN + barWidth, y + 9, paint)
                    }
                }
            } finally {
                document.finishPage(page)
            }
        }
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
