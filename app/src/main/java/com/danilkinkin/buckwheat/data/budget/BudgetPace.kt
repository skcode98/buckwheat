package com.danilkinkin.buckwheat.data.budget

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max

// Calendar-day budget math. Dates are LocalDate on purpose: the older
// util/countDays derives days from epoch milliseconds (ceil(millis / DAY)), which
// is DST-fragile (a 23/25-hour day can shave or add a day). Pure so it is
// trivially unit-testable.

enum class BudgetLevel { OK, WARNING, OVER }

const val BUDGET_ALERT_NEAR_ID = 80
const val BUDGET_ALERT_REACHED_ID = 100
const val BUDGET_WARNING_PERCENT = 80

// Inclusive calendar days between today and the period finish: the finish day
// itself counts as one day left. Negative once the period is over.
fun daysLeftInclusive(today: LocalDate, finish: LocalDate): Long =
    ChronoUnit.DAYS.between(today, finish) + 1

// Even split of what is left over the days left. Zero once nothing is left or
// the period is over, so callers never show a negative "daily" allowance.
fun recommendedDailySpend(remaining: BigDecimal, daysLeft: Long): BigDecimal {
    if (remaining <= BigDecimal.ZERO || daysLeft <= 0) {
        return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_EVEN)
    }
    return remaining.divide(max(1L, daysLeft).toBigDecimal(), 2, RoundingMode.HALF_EVEN)
}

// Ratio form (spent / budget) for callers that already have the fraction.
fun budgetLevel(ratio: BigDecimal): BudgetLevel = budgetLevel(ratio, BigDecimal.ONE)

// Exact form without a rounded division: over only above the full budget,
// warning from 80% of it. A non-positive budget has no level.
fun budgetLevel(progress: BigDecimal, budget: BigDecimal): BudgetLevel = when {
    budget <= BigDecimal.ZERO -> BudgetLevel.OK
    progress > budget -> BudgetLevel.OVER
    progress.multiply(BigDecimal(100)) >= budget.multiply(BigDecimal(BUDGET_WARNING_PERCENT)) ->
        BudgetLevel.WARNING
    else -> BudgetLevel.OK
}

fun budgetLevelForAlertIds(alertIds: Set<Int>): BudgetLevel = when {
    BUDGET_ALERT_REACHED_ID in alertIds -> BudgetLevel.OVER
    BUDGET_ALERT_NEAR_ID in alertIds -> BudgetLevel.WARNING
    else -> BudgetLevel.OK
}

// Ids newly reached between two levels. A jump straight past 100 marks both 80
// and 100; the caller notifies only the highest one. Downgrades mark nothing
// (the ledger is resynced separately).
fun alertIdsToMark(oldLevel: BudgetLevel, newLevel: BudgetLevel): Set<Int> {
    if (newLevel <= oldLevel) return emptySet()
    val ids = mutableSetOf<Int>()
    if (newLevel >= BudgetLevel.WARNING && oldLevel < BudgetLevel.WARNING) {
        ids += BUDGET_ALERT_NEAR_ID
    }
    if (newLevel >= BudgetLevel.OVER && oldLevel < BudgetLevel.OVER) {
        ids += BUDGET_ALERT_REACHED_ID
    }
    return ids
}

// Drops ledger entries that belong to an older period, so a new period re-arms
// the alerts while the ledger stays small.
fun pruneBudgetAlertNotified(notified: Map<Int, Long>, periodStartEpochDay: Long): Map<Int, Long> =
    notified.filterValues { it == periodStartEpochDay }
