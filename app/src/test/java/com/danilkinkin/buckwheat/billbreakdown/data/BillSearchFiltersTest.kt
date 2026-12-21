package com.danilkinkin.buckwheat.billbreakdown.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Date

// Day semantics for the bill filters: a picked date covers the whole local day
// and an inverted From/To is ordered instead of matching nothing.
class BillSearchFiltersTest {

    private fun localDate(
        year: Int,
        month: Int,
        day: Int,
        hour: Int = 0,
        minute: Int = 0,
        second: Int = 0,
        millisecond: Int = 0,
    ): Date = Calendar.getInstance().apply {
        clear()
        set(year, month, day, hour, minute, second)
        set(Calendar.MILLISECOND, millisecond)
    }.time

    @Test
    fun startOfDayStripsTheTimeOfDay() {
        val saved = localDate(2026, Calendar.DECEMBER, 21, 18, 42, 13, 500)
        assertEquals(localDate(2026, Calendar.DECEMBER, 21), saved.startOfDay())
    }

    @Test
    fun startOfNextDayIsTheNextMidnight() {
        val saved = localDate(2026, Calendar.DECEMBER, 21, 23, 59, 59, 999)
        assertEquals(localDate(2026, Calendar.DECEMBER, 22), saved.startOfNextDay())
    }

    @Test
    fun halfOpenRangeCoversTheWholeSelectedDayAndNothingAfterIt() {
        val selected = localDate(2026, Calendar.DECEMBER, 21, 8, 30)
        val start = selected.startOfDay()
        val end = selected.startOfNextDay()

        val sameDay = localDate(2026, Calendar.DECEMBER, 21, 19, 5)
        assertTrue(!sameDay.before(start) && sameDay.before(end))

        val nextDay = localDate(2026, Calendar.DECEMBER, 22)
        assertFalse(!nextDay.before(start) && nextDay.before(end))
    }

    @Test
    fun normalizeSwapsAnInvertedRange() {
        val from = localDate(2026, Calendar.DECEMBER, 25)
        val to = localDate(2026, Calendar.DECEMBER, 20)
        assertEquals(Pair<Date?, Date?>(to, from), normalizeDayRange(from, to))
    }

    @Test
    fun normalizeKeepsOrderedAndOpenEndedRanges() {
        val from = localDate(2026, Calendar.DECEMBER, 20)
        val to = localDate(2026, Calendar.DECEMBER, 25)
        assertEquals(Pair<Date?, Date?>(from, to), normalizeDayRange(from, to))
        assertEquals(Pair<Date?, Date?>(from, null), normalizeDayRange(from, null))
        assertEquals(Pair<Date?, Date?>(null, to), normalizeDayRange(null, to))
        assertEquals(Pair<Date?, Date?>(null, null), normalizeDayRange(null, null))
    }
}
