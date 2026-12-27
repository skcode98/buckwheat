package com.danilkinkin.buckwheat.analytics.report

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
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

internal fun currentReportRows(
    rows: List<Transaction>,
    accountIds: String,
    defaultId: Long?,
    start: Date? = null,
    end: Date? = null,
): List<Transaction> {
    val scope = parseAccountIds(accountIds)
    return reportRows(rows, start, end).filter { isAccountInBudgetScope(it.accountId, scope, defaultId) }
}

private fun reportRows(rows: List<Transaction>, start: Date?, end: Date?): List<Transaction> {
    val first = start?.toLocalDate()
    val last = end?.toLocalDate()
    return rows.filter {
        val day = it.date.toLocalDate()
        !it.isBudgetMarker && !it.isDeleted && (first == null || day >= first) && (last == null || day <= last)
    }
}

/** Totals the period's transactions into a report; SPENT rows feed the category list. */
fun periodReport(
    transactions: List<Transaction>,
    budget: BigDecimal,
    start: Date?,
    end: Date?,
): PeriodReport {
    val first = start?.toLocalDate()
    val until = end?.toLocalDate()
    val real = reportRows(transactions, start, end)
    val spentRows = real.filter { it.type == TransactionType.SPENT }
    val last = until ?: spentRows.maxOfOrNull { it.date.toLocalDate() }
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
