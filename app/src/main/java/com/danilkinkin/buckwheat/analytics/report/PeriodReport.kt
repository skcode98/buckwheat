package com.danilkinkin.buckwheat.analytics.report

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.util.Date
import com.danilkinkin.buckwheat.util.toLocalDate
import java.time.temporal.ChronoUnit

private const val OTHERS = "Others"

data class ReportCategory(val name: String, val total: BigDecimal)

/** Everything the PDF needs, already totalled. */
data class PeriodReport(
    val start: Date?,
    val end: Date?,
    val budget: BigDecimal,
    val spent: BigDecimal,
    val income: BigDecimal,
    val categories: List<ReportCategory>,
    val timeline: List<BigDecimal> = emptyList(),
) {
    val remaining: BigDecimal get() = budget - spent
}

/** Totals the period's transactions into a report; SPENT rows feed the category list. */
fun periodReport(
    transactions: List<Transaction>,
    budget: BigDecimal,
    start: Date?,
    end: Date?,
): PeriodReport {
    val real = transactions.filter { !it.isBudgetMarker }
    val spentRows = real.filter { it.type == TransactionType.SPENT }
    val first = start?.toLocalDate()
    val last = end?.toLocalDate() ?: spentRows.maxOfOrNull { it.date.toLocalDate() }
    val timeline = if (first == null || last == null || last < first) emptyList() else {
        val days = ChronoUnit.DAYS.between(first, last) + 1L
        val bins = MutableList(minOf(days, 28L).toInt()) { BigDecimal.ZERO }
        spentRows.forEach { row ->
            val offset = ChronoUnit.DAYS.between(first, row.date.toLocalDate())
            if (offset in 0L until days) {
                val index = (offset * bins.size / days).toInt()
                bins[index] = bins[index] + row.value
            }
        }
        bins
    }
    return PeriodReport(
        timeline = timeline,
        start = start,
        end = end,
        budget = budget,
        spent = spentRows.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value },
        income = real.filter { it.type == TransactionType.INCOME }
            .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value },
        categories = spentRows
            .groupBy { it.category.orEmpty().ifBlank { OTHERS } }
            .map { (name, rows) -> ReportCategory(name, rows.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }) }
            .sortedByDescending { it.total },
    )
}
