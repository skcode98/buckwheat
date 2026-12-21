package com.danilkinkin.buckwheat.data

import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_CUSTOM
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_DAILY
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_MONTHLY
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_WEEKLY
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_YEARLY
import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.budget.normalizeAccountIds
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.data.budget.presetFinishDate
import com.danilkinkin.buckwheat.util.DAY
import com.danilkinkin.buckwheat.util.roundToDay
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BudgetPeriodTest {

    private fun day(year: Int, month: Int, day: Int) = LocalDate.of(year, month, day).toDate()

    private val today = day(2026, 10, 19)

    @Test
    fun futureStartIsPulledBackToToday() {
        val result = normalizePeriodStart(day(2026, 10, 31), day(2026, 10, 31), today)

        assertEquals(day(2026, 10, 19), result)
    }

    @Test
    fun degenerateSingleDayRangeDoesNotStartOnFinish() {
        val result = normalizePeriodStart(day(2026, 10, 1), day(2026, 10, 1), today)

        assertTrue(result.before(day(2026, 10, 1)))
    }

    @Test
    fun normalPastStartIsPreserved() {
        val result = normalizePeriodStart(day(2026, 10, 1), day(2026, 10, 31), today)

        assertEquals(day(2026, 10, 1), result)
    }

    @Test
    fun startIsNeverAfterToday() {
        val result = normalizePeriodStart(day(2026, 10, 25), day(2026, 10, 31), today)

        assertTrue(!result.after(today))
    }

    @Test
    fun startIsAlwaysBeforeFinishDay() {
        val result = normalizePeriodStart(day(2026, 10, 20), day(2026, 10, 19), today)

        assertTrue(result.before(roundToDay(day(2026, 10, 19))))
    }

    @Test
    fun timeOfDayIsStripped() {
        val startWithTime = java.util.Date(day(2026, 10, 1).time + 13 * 60 * 60 * 1000)
        val result = normalizePeriodStart(startWithTime, day(2026, 10, 31), today)

        assertEquals(day(2026, 10, 1), result)
    }

    @Test
    fun invariantsHoldForEveryStart() {
        val finish = day(2026, 10, 31)
        for (offsetDays in -60..60) {
            val start = java.util.Date(today.time + offsetDays.toLong() * DAY)
            val result = normalizePeriodStart(start, finish, today)

            assertTrue("start must not be after today", !result.after(today))
            assertTrue("start must be before finish", result.before(roundToDay(finish)))
        }
    }

    @Test
    fun accountIdsAreNormalizedForPersistence() {
        assertEquals("", normalizeAccountIds(""))
        assertEquals("1,3,7", normalizeAccountIds("7, 3,1,3"))
        assertEquals("2", normalizeAccountIds("2,abc,-1,0"))
    }

    @Test
    fun accountScopeParsingAndMembership() {
        assertEquals(setOf(1L, 3L), parseAccountIds("3, 1,3,abc,0"))

        // Empty scope = all accounts.
        assertTrue(isAccountInBudgetScope(5L, emptySet()))
        assertTrue(isAccountInBudgetScope(5L, setOf(5L)))
        assertFalse(isAccountInBudgetScope(6L, setOf(5L)))
        // Legacy null-account rows resolve to the default account.
        assertTrue(isAccountInBudgetScope(null, setOf(5L), defaultAccountId = 5L))
        assertFalse(isAccountInBudgetScope(null, setOf(5L), defaultAccountId = 6L))
        // Unknown default: keep the row instead of silently dropping it.
        assertTrue(isAccountInBudgetScope(null, setOf(5L), defaultAccountId = null))
    }

    @Test
    fun periodPresetsPrefillTheFinishDate() {
        val start = LocalDate.of(2026, 1, 31)

        assertEquals(start, presetFinishDate(PERIOD_TYPE_DAILY, start))
        assertEquals(LocalDate.of(2026, 2, 6), presetFinishDate(PERIOD_TYPE_WEEKLY, start))
        // Jan 31 + 1 month clamps to Feb 28 (2026 is not a leap year), minus one day.
        assertEquals(LocalDate.of(2026, 2, 27), presetFinishDate(PERIOD_TYPE_MONTHLY, start))
        assertEquals(LocalDate.of(2027, 1, 30), presetFinishDate(PERIOD_TYPE_YEARLY, start))
        assertEquals(null, presetFinishDate(PERIOD_TYPE_CUSTOM, start))
    }
}
