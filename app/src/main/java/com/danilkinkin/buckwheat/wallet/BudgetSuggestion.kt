package com.danilkinkin.buckwheat.wallet

import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.archivedWithoutActiveCopies
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class BudgetLookback(val months: Int?) {
    ONE(1),
    THREE(3),
    SIX(6),
    TWELVE(12),
    ALL(null),
}

data class BudgetHistoryMonth(
    val month: YearMonth,
    val spent: BigDecimal,
    val budget: BigDecimal?,
)

data class BudgetPreviousPeriod(
    val id: Int,
    val start: LocalDate,
    val finish: LocalDate,
    val budget: BigDecimal,
    val spent: BigDecimal,
    val isImported: Boolean,
) {
    val days: Int
        get() = ChronoUnit.DAYS.between(start, finish).toInt().coerceAtLeast(0) + 1
}

data class BudgetSuggestion(
    val lookback: BudgetLookback,
    val months: List<BudgetHistoryMonth>,
    val average: BigDecimal,
    val suggested: BigDecimal,
    val from: LocalDate,
    val to: LocalDate,
) {
    val totalSpent: BigDecimal = months.fold(BigDecimal.ZERO) { acc, item -> acc + item.spent }
    val monthCount: Int get() = months.size
}

data class BudgetHistory(
    val months: List<BudgetHistoryMonth>,
    val periods: List<BudgetPreviousPeriod>,
) {
    fun monthsFor(lookback: BudgetLookback): List<BudgetHistoryMonth> {
        val count = lookback.months ?: return months
        return months.takeLast(count)
    }

    fun suggestionFor(lookback: BudgetLookback): BudgetSuggestion? {
        val selected = monthsFor(lookback)
        if (selected.isEmpty()) return null
        val total = selected.fold(BigDecimal.ZERO) { acc, item -> acc + item.spent }
        val average = total.divide(selected.size.toBigDecimal(), 2, RoundingMode.HALF_UP)
        if (average <= BigDecimal.ZERO) return null
        return BudgetSuggestion(
            lookback = lookback,
            months = selected,
            average = average,
            suggested = roundBudgetSuggestion(average),
            from = selected.first().month.atDay(1),
            to = selected.last().month.atEndOfMonth(),
        )
    }

    fun previousFor(lookback: BudgetLookback, today: LocalDate = LocalDate.now()): List<BudgetPreviousPeriod> {
        val count = lookback.months ?: return periods
        val start = YearMonth.from(today).minusMonths(count.toLong()).atDay(1)
        return periods.filter { !it.finish.isBefore(start) }
    }
}

internal fun roundBudgetSuggestion(average: BigDecimal): BigDecimal {
    if (average <= BigDecimal.ZERO) return BigDecimal.ZERO
    val scaled = average.setScale(0, RoundingMode.CEILING)
    val magnitude = when {
        scaled >= BigDecimal(1000) -> BigDecimal(100)
        scaled >= BigDecimal(100) -> BigDecimal(10)
        else -> BigDecimal(5)
    }
    return scaled
        .divide(magnitude, 0, RoundingMode.CEILING)
        .multiply(magnitude)
}

/**
 * Builds the completed-month spend history used by the suggested-budget sheet.
 * Archived rows are deduped against active rows so a period that was archived while still
 * present in `transactions` is never counted twice.
 */
internal fun buildBudgetHistory(
    activeSpends: List<Transaction>,
    archivedTransactions: List<ArchivedTransaction>,
    budgetPeriods: List<BudgetPeriod>,
    today: LocalDate = LocalDate.now(),
): BudgetHistory {
    val archived = archivedWithoutActiveCopies(activeSpends, archivedTransactions.map { it.toTransaction() })
    val spends = (activeSpends + archived).filter {
        it.type == TransactionType.SPENT && !it.isDeleted && !it.isBudgetMarker
    }

    val spendByMonth = mutableMapOf<YearMonth, BigDecimal>()
    for (spend in spends) {
        val month = YearMonth.from(spend.date.toLocalDate())
        spendByMonth[month] = (spendByMonth[month] ?: BigDecimal.ZERO) + spend.value
    }

    val budgetByMonth = mutableMapOf<YearMonth, BigDecimal>()
    val activePeriodMonths = mutableSetOf<YearMonth>()
    for (period in budgetPeriods) {
        val month = YearMonth.from(period.startDate.toLocalDate())
        if (period.budget > BigDecimal.ZERO) {
            budgetByMonth[month] = (budgetByMonth[month] ?: BigDecimal.ZERO) + period.budget
            activePeriodMonths.add(month)
        }
        if (period.totalSpent > BigDecimal.ZERO) activePeriodMonths.add(month)
    }

    val currentMonth = YearMonth.from(today)
    val allMonths = buildSet {
        addAll(spendByMonth.keys)
        addAll(budgetByMonth.keys)
        addAll(activePeriodMonths)
    }.filter { it < currentMonth }.sorted()

    val months = allMonths.map { month ->
        BudgetHistoryMonth(
            month = month,
            spent = spendByMonth[month] ?: BigDecimal.ZERO,
            budget = budgetByMonth[month]?.takeIf { it > BigDecimal.ZERO },
        )
    }

    val periods = budgetPeriods
        .filter { it.budget > BigDecimal.ZERO }
        .map { period ->
            val start = period.startDate.toLocalDate()
            val finish = (period.actualFinishDate ?: period.finishDate).toLocalDate()
            BudgetPreviousPeriod(
                id = period.id,
                start = start,
                finish = finish,
                budget = period.budget,
                spent = period.totalSpent,
                isImported = period.isImported,
            )
        }
        .sortedWith(compareByDescending<BudgetPreviousPeriod> { it.start }.thenByDescending { it.id })

    return BudgetHistory(months = months, periods = periods)
}
