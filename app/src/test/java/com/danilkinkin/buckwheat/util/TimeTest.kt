package com.danilkinkin.buckwheat.util

import java.time.LocalDate
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class TimeTest {

    private fun withDefaultZone(zone: String, block: () -> Unit) {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(zone))
            block()
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun countDaysIsInclusive() {
        withDefaultZone("UTC") {
            assertEquals(
                1,
                countDays(
                    LocalDate.of(2026, 3, 10).toDate(),
                    LocalDate.of(2026, 3, 10).toDate(),
                ),
            )
            assertEquals(
                5,
                countDays(
                    LocalDate.of(2026, 3, 14).toDate(),
                    LocalDate.of(2026, 3, 10).toDate(),
                ),
            )
        }
    }

    @Test
    fun countDaysAcrossSpringForwardUsesCalendarDays() {
        // Europe/Berlin springs forward on 2026-03-29: that day is only 23 hours long.
        withDefaultZone("Europe/Berlin") {
            assertEquals(
                3,
                countDays(
                    LocalDate.of(2026, 3, 30).toDate(),
                    LocalDate.of(2026, 3, 28).toDate(),
                ),
            )
        }
    }

    @Test
    fun countDaysAcrossFallBackUsesCalendarDays() {
        // Europe/Berlin falls back on 2026-10-25: that day is 25 hours long.
        withDefaultZone("Europe/Berlin") {
            assertEquals(
                3,
                countDays(
                    LocalDate.of(2026, 10, 26).toDate(),
                    LocalDate.of(2026, 10, 24).toDate(),
                ),
            )
        }
    }
}
