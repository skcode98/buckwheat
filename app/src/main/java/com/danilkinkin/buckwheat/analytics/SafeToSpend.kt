package com.danilkinkin.buckwheat.analytics

import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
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
        val daysRemaining = max(0L, ChronoUnit.DAYS.between(today, periodFinish) + 1)
        if (daysRemaining == 0L) return Result(BigDecimal.ZERO, BigDecimal.ZERO, 0, BigDecimal.ZERO)
        // periodSpent includes today. Split the opening balance, then deduct today's purchases once.
        val remaining = budget - (periodSpent - spentToday) - upcomingRecurringTotal
        val dailyAllowance = if (remaining <= BigDecimal.ZERO) {
            BigDecimal.ZERO
        } else {
            remaining.divide(BigDecimal.valueOf(daysRemaining), 2, RoundingMode.DOWN)
        }
        val safeToday = (dailyAllowance - spentToday)
            .coerceAtLeast(BigDecimal.ZERO)
            .setScale(2, RoundingMode.DOWN)
        return Result(
            safeToday = safeToday,
            dailyAllowance = dailyAllowance,
            daysRemaining = daysRemaining,
            upcomingRecurringTotal = upcomingRecurringTotal,
        )
    }

    // Next due date for a template: an explicit lifecycle date wins (an overdue one is
    // due now), otherwise the next occurrence of day_of_month/anchor from today.
    fun nextDueDate(template: RecurringTemplate, today: LocalDate): LocalDate {
        template.nextPaymentDate?.toLocalDate()?.let { stored ->
            return if (stored.isBefore(today)) today else stored
        }
        val anchor = template.anchorDate?.toLocalDate()
            ?: today.withDayOfMonth(minOf(template.dayOfMonth, today.lengthOfMonth()))
        return template.cadenceSpec.dueOnOrAfter(anchor, today)
    }

    // Sums every occurrence inside the horizon, not just one per template: a weekly
    // subscription can be due twice in seven days.
    fun upcomingRecurringTotal(
        templates: List<RecurringTemplate>,
        today: LocalDate,
        horizonDays: Long = 7,
        periodFinish: LocalDate? = null,
    ): BigDecimal {
        val horizon = minOf(today.plusDays(horizonDays), periodFinish ?: LocalDate.MAX)
        return templates
            .filter { it.isEffectivelyActive }
            .fold(BigDecimal.ZERO) { acc, template ->
                val anchor = template.anchorDate?.toLocalDate()
                    ?: template.nextPaymentDate?.toLocalDate()
                    ?: today.withDayOfMonth(minOf(template.dayOfMonth, today.lengthOfMonth()))
                var due = nextDueDate(template, today)
                var total = acc
                var guard = 0
                while (!due.isAfter(horizon) && guard < 64) {
                    total += template.amount
                    due = template.cadenceSpec.nextOccurrence(anchor, due)
                    guard++
                }
                total
            }
    }
}
