package com.danilkinkin.buckwheat.analytics.report

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.util.Date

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
    return PeriodReport(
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
