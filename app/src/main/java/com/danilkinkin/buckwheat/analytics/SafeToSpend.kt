package com.danilkinkin.buckwheat.analytics

import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.max

// "Safe to spend today": the amount that can still be spent today while keeping the
// remaining days of the period at the same daily allowance, after reserving money for
// recurring payments due in the next week. Deterministic BigDecimal math, no model.
object SafeToSpend {

    data class Result(
        val safeToday: BigDecimal,
        val dailyAllowance: BigDecimal,
        val daysRemaining: Long,
        val upcomingRecurringTotal: BigDecimal,
    )

    fun calculate(
        budget: BigDecimal,
        periodSpent: BigDecimal,
        spentToday: BigDecimal,
        upcomingRecurringTotal: BigDecimal,
        today: LocalDate,
        periodFinish: LocalDate,
    ): Result {
        val daysRemaining = max(1L, ChronoUnit.DAYS.between(today, periodFinish) + 1)
        val remaining = budget - periodSpent - upcomingRecurringTotal
        val dailyAllowance = if (remaining <= BigDecimal.ZERO) {
            BigDecimal.ZERO
        } else {
            remaining.divide(BigDecimal.valueOf(daysRemaining), 2, RoundingMode.HALF_UP)
        }
        val safeToday = (dailyAllowance - spentToday)
            .coerceAtLeast(BigDecimal.ZERO)
            .setScale(2, RoundingMode.HALF_UP)
        return Result(
            safeToday = safeToday,
            dailyAllowance = dailyAllowance,
            daysRemaining = daysRemaining,
            upcomingRecurringTotal = upcomingRecurringTotal,
        )
    }

    fun nextDueDate(template: RecurringTemplate, today: LocalDate): LocalDate {
        val thisMonth = YearMonth.from(today)
        val candidate = thisMonth.atDay(minOf(template.dayOfMonth, thisMonth.lengthOfMonth()))
        if (candidate >= today) return candidate
        val nextMonth = thisMonth.plusMonths(1)
        return nextMonth.atDay(minOf(template.dayOfMonth, nextMonth.lengthOfMonth()))
    }

    fun upcomingRecurringTotal(
        templates: List<RecurringTemplate>,
        today: LocalDate,
        horizonDays: Long = 7,
    ): BigDecimal {
        val horizon = today.plusDays(horizonDays)
        return templates
            .filter { it.enabled }
            .filter { template ->
                val due = nextDueDate(template, today)
                !due.isBefore(today) && !due.isAfter(horizon)
            }
            .fold(BigDecimal.ZERO) { acc, template -> acc + template.amount }
    }
}
