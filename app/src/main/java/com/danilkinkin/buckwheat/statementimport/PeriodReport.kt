package com.danilkinkin.buckwheat.statementimport

import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.settings.PeriodSummary
import java.math.BigDecimal
import java.util.Date

// Flat, renderer-agnostic period report: the PDF writer, the XLSX writer and previews
// all consume this one shape so totals can never disagree between formats.
data class PeriodReportData(
    val title: String,
    val periodStart: Date,
    val periodEnd: Date,
    val currencyCode: String,
    val budget: BigDecimal,
    val totalSpent: BigDecimal,
    val totalIncome: BigDecimal,
    val categories: List<ReportCategoryTotal>,
    val transactions: List<ReportTransaction>,
)

data class ReportCategoryTotal(
    val name: String,
    val total: BigDecimal,
)

data class ReportTransaction(
    val date: Date,
    val comment: String,
    val type: TransactionType,
    val amount: BigDecimal,
    val categoryName: String?,
    val accountName: String?,
)

fun buildPeriodReportData(
    title: String,
    summary: PeriodSummary,
    spends: List<Transaction>,
    accountNames: Map<Long, String>,
    currencyCode: String,
): PeriodReportData {
    val totalSpent = spends
        .filter { it.type == TransactionType.SPENT }
        .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
    val totalIncome = spends
        .filter { it.type == TransactionType.INCOME && !it.isBudgetMarker }
        .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }

    return PeriodReportData(
        title = title,
        periodStart = summary.startDate,
        periodEnd = summary.endDate,
        currencyCode = currencyCode,
        budget = summary.budget,
        totalSpent = totalSpent,
        totalIncome = totalIncome,
        categories = summary.categories.map { category ->
            ReportCategoryTotal(
                name = category.key.reportName(),
                total = category.total,
            )
        },
        // Transfer and budget-marker rows are not spend/income lines; keep them out of
        // the report listing (totals above already exclude both types).
        transactions = spends
            .filter {
                !it.isBudgetMarker &&
                    (it.type == TransactionType.SPENT || it.type == TransactionType.INCOME)
            }
            .map { tx ->
            ReportTransaction(
                date = tx.date,
                comment = tx.comment,
                type = tx.type,
                amount = tx.value,
                categoryName = tx.category?.takeIf { it.isNotBlank() },
                accountName = tx.accountId?.let { accountNames[it] },
            )
        },
    )
}

private fun CategoryKey.reportName(): String = when (this) {
    is CategoryKey.BuiltIn -> category.name
    is CategoryKey.Custom -> name
}
