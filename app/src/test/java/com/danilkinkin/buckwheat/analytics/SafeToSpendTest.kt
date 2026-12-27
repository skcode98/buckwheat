package com.danilkinkin.buckwheat.analytics

import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.recurring.RecurringCadence
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class SafeToSpendTest {

    private fun assertAmount(expected: String, actual: BigDecimal) {
        assertEquals(0, BigDecimal(expected).compareTo(actual))
    }

    @Test
    fun allowanceAndSafeToday() {
        val result = SafeToSpend.calculate(
            budget = BigDecimal("50000"),
            periodSpent = BigDecimal("250"),
            spentToday = BigDecimal("250"),
            upcomingRecurringTotal = BigDecimal.ZERO,
            today = LocalDate.of(2026, 12, 7),
            periodFinish = LocalDate.of(2026, 12, 31),
        )

        assertEquals(25L, result.daysRemaining)
        assertAmount("2000.00", result.dailyAllowance)
        assertAmount("1750.00", result.safeToday)
    }

    @Test
    fun upcomingRecurringReservesBudget() {
        val result = SafeToSpend.calculate(
            budget = BigDecimal("50000"),
            periodSpent = BigDecimal("250"),
            spentToday = BigDecimal("250"),
            upcomingRecurringTotal = BigDecimal("1000"),
            today = LocalDate.of(2026, 12, 7),
            periodFinish = LocalDate.of(2026, 12, 31),
        )

        assertAmount("1960.00", result.dailyAllowance)
        assertAmount("1710.00", result.safeToday)
    }

    @Test
    fun finalDayDeductsTodaysPurchasesOnceAndExpiredPlanAllowsNothing() {
        val today = LocalDate.of(2026, 12, 31)
        fun safe(end: LocalDate) = SafeToSpend.calculate(
            BigDecimal("500"), BigDecimal("430"), BigDecimal("30"), BigDecimal.ZERO, today, end,
        )
        assertAmount("70", safe(today).safeToday)
        assertAmount("0", safe(today.minusDays(1)).safeToday)
        assertEquals(0L, safe(today.minusDays(1)).daysRemaining)
    }

    @Test
    fun overspentFloorsAtZero() {
        val result = SafeToSpend.calculate(
            budget = BigDecimal("100"),
            periodSpent = BigDecimal("200"),
            spentToday = BigDecimal("50"),
            upcomingRecurringTotal = BigDecimal.ZERO,
            today = LocalDate.of(2026, 12, 7),
            periodFinish = LocalDate.of(2026, 12, 31),
        )

        assertAmount("0.00", result.dailyAllowance)
        assertAmount("0.00", result.safeToday)
    }

    private fun template(day: Int, amount: String, enabled: Boolean = true) = RecurringTemplate(
        amount = BigDecimal(amount),
        comment = "T$day",
        dayOfMonth = day,
        enabled = enabled,
    )

    @Test
    fun upcomingWindowIncludesTodayThroughPlusSeven() {
        val today = LocalDate.of(2026, 12, 7)
        val total = SafeToSpend.upcomingRecurringTotal(
            templates = listOf(
                template(7, "100"), // today
                template(8, "100"), // tomorrow
                template(14, "50"), // +7 days
                template(15, "999"), // +8 days: outside window
                template(8, "5555", enabled = false), // disabled
            ),
            today = today,
        )

        assertAmount("250", total)
    }

    @Test
    fun reserveStopsAtTheBudgetEnd() {
        val today = LocalDate.of(2026, 12, 7)
        val bills = listOf(template(7, "50"), template(8, "20"), template(9, "30"))
        assertAmount("70", SafeToSpend.upcomingRecurringTotal(bills, today, periodFinish = today.plusDays(1)))
    }

    @Test
    fun nextDueClampsToMonthLength() {
        val template = template(31, "100")

        assertEquals(
            LocalDate.of(2027, 2, 28),
            SafeToSpend.nextDueDate(template, LocalDate.of(2027, 2, 1)),
        )
        assertEquals(
            LocalDate.of(2027, 1, 31),
            SafeToSpend.nextDueDate(template, LocalDate.of(2027, 1, 15)),
        )
    }

    @Test
    fun weeklyCadenceCanOccurTwiceInTheHorizon() {
        val today = LocalDate.of(2026, 12, 7)
        val weekly = RecurringTemplate(
            amount = BigDecimal("100"),
            comment = "Weekly",
            dayOfMonth = 7,
            cadence = RecurringCadence.Weekly.storageKey,
            anchorDate = today.toDate(),
        )

        assertAmount("200", SafeToSpend.upcomingRecurringTotal(listOf(weekly), today))
    }
}
