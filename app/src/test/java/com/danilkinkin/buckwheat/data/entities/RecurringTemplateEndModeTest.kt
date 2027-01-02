package com.danilkinkin.buckwheat.data.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

class RecurringTemplateEndModeTest {
    private fun date(local: LocalDate): Date = Date.from(local.atStartOfDay(ZoneId.systemDefault()).toInstant())
    private fun template(endMode: RecurringEndMode, endDate: LocalDate? = null, remaining: Int? = null) = RecurringTemplate(
        amount = BigDecimal("100"),
        comment = "Rent",
        dayOfMonth = 1,
        endMode = endMode,
        endDate = endDate?.let(::date),
        remainingCount = remaining,
    )

    @Test
    fun afterCountDecrementsAndStops() {
        val t = template(RecurringEndMode.AFTER_COUNT, remaining = 2)
        val next = t.afterRecordingOccurrence(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1))
        assertEquals(1, next.remainingCount)
        assertTrue(next.enabled)
        val last = next.afterRecordingOccurrence(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 3, 1))
        assertEquals(0, last.remainingCount)
        assertFalse(last.enabled)
        assertTrue(last.isExhausted(LocalDate.of(2026, 3, 1)))
    }

    @Test
    fun untilDateStopsWhenNextPassesEnd() {
        val t = template(RecurringEndMode.UNTIL_DATE, endDate = LocalDate.of(2026, 2, 15))
        val next = t.afterRecordingOccurrence(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 3, 1))
        assertFalse(next.enabled)
        assertTrue(next.allowsOccurrence(LocalDate.of(2026, 2, 1)))
        assertFalse(next.allowsOccurrence(LocalDate.of(2026, 2, 16)))
    }
}
