package com.danilkinkin.buckwheat.wealth

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class WealthRemainingTest {
    private val m = YearMonth.of(2026, 1)

    @Test
    fun financialHealthHasSavingsRateAndNoLoanDti() {
        val health = FinancialHealth(
            listOf(
                Entry(m, Group.INCOME, actual = 1000),
                Entry(m, Group.HOME, actual = 300),
                Entry(m, Group.ACCOUNT, balance = 1500),
                Entry(m, Group.SAVING, actual = 200)
            )
        )
        assertEquals(20.0, health.savingsRate!!, 0.001)
        assertEquals(0.0, health.noLoanDti, 0.001)
        assertNull(health.dti)
    }

    @Test
    fun financialHealthPreservesScoreBehavior() {
        val health = FinancialHealth(
            listOf(
                Entry(m, Group.INCOME, actual = 1000),
                Entry(m, Group.LOAN, plan = 200),
                Entry(m, Group.HOME, actual = 300),
                Entry(m, Group.ACCOUNT, balance = 1500),
                Entry(m, Group.SAVING, actual = 200)
            )
        )
        assertEquals(3.0, health.cover!!, 0.001)
        assertEquals(20.0, health.dti!!, 0.001)
        assertEquals(100, health.score)
    }

    @Test
    fun duplicatesMatchSameNameOwnerGroupMonthAmount() {
        val candidate = Entry(m, Group.HOME, name = "Rent", owner = "A", plan = 1000, actual = 1000, day = 5)
        val existing = listOf(
            Entry(m, Group.HOME, id = 1, name = " rent ", owner = "a", plan = 1000, actual = 1000, day = 5)
        )
        val found = duplicates(candidate, existing)
        assertEquals(1, found.size)
        assertEquals(1L, found[0].id)
    }

    @Test
    fun duplicatesExcludeDifferentOwnerOrGroup() {
        val candidate = Entry(m, Group.HOME, name = "Rent", owner = "A", plan = 1000, actual = 1000, day = 5)
        val existing = listOf(
            Entry(m, Group.HOME, id = 1, name = "Rent", owner = "B", plan = 1000, actual = 1000, day = 5),
            Entry(m, Group.PERSONAL, id = 2, name = "Rent", owner = "A", plan = 1000, actual = 1000, day = 5)
        )
        assertTrue(duplicates(candidate, existing).isEmpty())
    }

    @Test
    fun duplicatesAllowDayBoundary() {
        val endOfJan = YearMonth.of(2026, 1)
        val startOfFeb = YearMonth.of(2026, 2)
        val candidate = Entry(startOfFeb, Group.HOME, name = "Rent", owner = "A", plan = 1000, actual = 1000, day = 1)
        val existing = listOf(
            Entry(endOfJan, Group.HOME, id = 1, name = "Rent", owner = "A", plan = 1000, actual = 1000, day = 31)
        )
        assertEquals(1, duplicates(candidate, existing).size)
    }

    @Test
    fun duplicatesExcludeSameId() {
        val candidate = Entry(m, Group.HOME, id = 5, name = "Rent", owner = "A", plan = 1000, actual = 1000, day = 5)
        val existing = listOf(
            Entry(m, Group.HOME, id = 5, name = "Rent", owner = "A", plan = 1000, actual = 1000, day = 5)
        )
        assertTrue(duplicates(candidate, existing).isEmpty())
    }

    @Test
    fun reminderSummaryCountsOverdueAndDueSoon() {
        val today = LocalDate.of(2026, 1, 10)
        val rows = listOf(
            Entry(YearMonth.of(2026, 1), Group.HOME, name = "Rent", plan = 1000, actual = 0, day = 9),
            Entry(YearMonth.of(2026, 1), Group.HOME, name = "Food", plan = 500, actual = 0, day = 12),
            Entry(YearMonth.of(2026, 1), Group.HOME, name = "Later", plan = 500, actual = 0, day = 20)
        )
        val (count, monthClose) = com.danilkinkin.buckwheat.notifications.wealthReminderSummary(rows, emptySet(), today, 3)
        assertEquals(2, count)
        assertFalse(monthClose)
    }

    @Test
    fun reminderSummaryFlagsMonthClose() {
        val today = LocalDate.of(2026, 1, 30)
        val rows = listOf(Entry(YearMonth.of(2026, 1), Group.INCOME, name = "Salary", actual = 1000))
        val (_, monthClose) = com.danilkinkin.buckwheat.notifications.wealthReminderSummary(rows, emptySet(), today, 1)
        assertTrue(monthClose)
    }
}
