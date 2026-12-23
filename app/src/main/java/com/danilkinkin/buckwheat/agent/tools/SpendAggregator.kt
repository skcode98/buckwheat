package com.danilkinkin.buckwheat.agent.tools

import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.categories.categoryKey
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// Pure aggregations over already-fetched transactions (plan §6). DAOs only fetch rows;
// every total, breakdown and search ranking is computed here so it can be unit-tested
// without a database.
object SpendAggregator {

    fun total(transactions: List<Transaction>): BigDecimal =
        transactions.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }

    fun spends(transactions: List<Transaction>): List<Transaction> =
        transactions.filter { it.type == TransactionType.SPENT }

    // One bucket per calendar day in [from, to] inclusive, empty days included as zero.
    fun dailySeries(
        transactions: List<Transaction>,
        from: LocalDate,
        to: LocalDate,
    ): List<DailyTotal> {
        if (to < from) return emptyList()
        val byDay = spends(transactions)
            .groupBy { it.date.toLocalDate() }
        val days = ChronoUnit.DAYS.between(from, to) + 1
        return (0 until days).map { offset ->
            val day = from.plusDays(offset)
            DailyTotal(day = day, total = byDay[day]?.let { total(it) } ?: BigDecimal.ZERO)
        }
    }

    data class DailyTotal(val day: LocalDate, val total: BigDecimal)

    fun categoryLabel(key: CategoryKey): String = when (key) {
        is CategoryKey.BuiltIn -> key.category.name
        is CategoryKey.Custom -> key.name
    }

    data class CategoryTotal(
        val label: String,
        val total: BigDecimal,
        val count: Int,
    )

    fun categoryBreakdown(transactions: List<Transaction>): List<CategoryTotal> {
        val grouped = spends(transactions).groupBy { categoryKey(it) }
        return grouped.entries
            .map { (key, txs) -> CategoryTotal(categoryLabel(key), total(txs), txs.size) }
            .filter { it.total > BigDecimal.ZERO }
            .sortedByDescending { it.total }
    }

    data class MerchantTotal(val name: String, val total: BigDecimal, val count: Int)

    fun topMerchants(transactions: List<Transaction>, limit: Int): List<MerchantTotal> {
        val grouped = transactions
            .groupBy { it.comment.trim().ifBlank { NO_COMMENT_LABEL } }
        return grouped.entries
            .map { (name, txs) -> MerchantTotal(name, total(txs), txs.size) }
            .sortedByDescending { it.total }
            .take(limit.coerceIn(1, MAX_ROWS))
    }

    // Keyword search over comment and resolved category label, newest first.
    fun search(
        transactions: List<Transaction>,
        query: String?,
        category: SpendCategory?,
        limit: Int,
    ): List<Transaction> {
        val needle = query?.trim()?.lowercase().orEmpty()
        return transactions
            .filter { tx ->
                val matchesQuery = needle.isEmpty() ||
                    tx.comment.lowercase().contains(needle) ||
                    categoryKey(tx).let { categoryLabel(it) }.lowercase().contains(needle)
                val matchesCategory = category == null ||
                    tx.category?.let { SpendCategory.fromStored(it) } == category ||
                    categoryLabel(categoryKey(tx)).equals(category.name, ignoreCase = true)
                matchesQuery && matchesCategory
            }
            .sortedByDescending { it.date.time }
            .take(limit.coerceAtLeast(1))
    }

    const val MAX_ROWS = 50
    const val NO_COMMENT_LABEL = "(no comment)"

    data class WhatIfResult(
        val categoryLabel: String,
        val windowSpend: BigDecimal,
        val savingFromCut: BigDecimal,
    )

    // Last-30-days math for "what if I cut food by 10%": pure Kotlin arithmetic, no model numbers.
    fun whatIf(
        transactions: List<Transaction>,
        category: SpendCategory?,
        cutPercent: Double,
        today: LocalDate,
    ): WhatIfResult {
        val from = today.minusDays(29)
        val window = spends(transactions).filter { tx ->
            val day = tx.date.toLocalDate()
            !day.isBefore(from) && !day.isAfter(today)
        }
        val scoped = if (category == null) {
            window
        } else {
            window.filter { categoryLabel(categoryKey(it)) == category.name }
        }
        val spend = total(scoped)
        val saving = spend.multiply(BigDecimal.valueOf(cutPercent.coerceIn(0.0, 100.0)))
            .divide(BigDecimal(100), 2, java.math.RoundingMode.HALF_UP)
        return WhatIfResult(
            categoryLabel = category?.name ?: "ALL",
            windowSpend = spend,
            savingFromCut = saving,
        )
    }

    // Next monthly payday: last income + 1 month, rolled forward until after today.
    fun nextPayday(lastIncomeDate: LocalDate?, today: LocalDate): LocalDate? {
        var candidate = lastIncomeDate?.plusMonths(1) ?: return null
        var guard = 0
        while (!candidate.isAfter(today) && guard < 24) {
            candidate = candidate.plusMonths(1)
            guard++
        }
        return candidate
    }

    data class YearReview(
        val year: Int,
        val totalSpent: BigDecimal,
        val totalIncome: BigDecimal,
        val topCategoryLabel: String?,
        val topCategoryTotal: BigDecimal,
        val biggestDay: LocalDate?,
        val biggestDayTotal: BigDecimal,
        val topMerchantName: String?,
        val topMerchantTotal: BigDecimal,
        val transactionCount: Int,
        val monthlyTotals: List<BigDecimal>,
    )

    fun yearReview(transactions: List<Transaction>, year: Int): YearReview {
        // Budget-marker rows are synthetic period income, not real money movement:
        // they must not inflate income totals or the transaction count (BIZ-04).
        val inYear = transactions.filter {
            it.date.toLocalDate().year == year && !it.isBudgetMarker
        }
        val yearSpends = spends(inYear)
        val monthly = (1..12).map { month ->
            total(yearSpends.filter { it.date.toLocalDate().monthValue == month })
        }
        val topCategory = categoryBreakdown(inYear).firstOrNull()
        val byDay = yearSpends.groupBy { it.date.toLocalDate() }
            .entries.map { (day, txs) -> day to total(txs) }
            .maxByOrNull { it.second }
        val topMerchant = topMerchants(yearSpends, 1).firstOrNull()
        return YearReview(
            year = year,
            totalSpent = total(yearSpends),
            totalIncome = total(inYear.filter { it.type == TransactionType.INCOME }),
            topCategoryLabel = topCategory?.label,
            topCategoryTotal = topCategory?.total ?: BigDecimal.ZERO,
            biggestDay = byDay?.first,
            biggestDayTotal = byDay?.second ?: BigDecimal.ZERO,
            topMerchantName = topMerchant?.name,
            topMerchantTotal = topMerchant?.total ?: BigDecimal.ZERO,
            transactionCount = inYear.size,
            monthlyTotals = monthly,
        )
    }
}

// java.util.Date -> LocalDate in the system zone, shared by the agent tools.
fun java.util.Date.toLocalDate(): java.time.LocalDate =
    toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate()
