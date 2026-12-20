package com.danilkinkin.buckwheat.data.recurring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class RecurringCadenceTest {

    @Test
    fun windowsMatchTheCadenceTable() {
        assertEquals(5..9, RecurringCadence.Weekly.window)
        assertEquals(25..36, RecurringCadence.Monthly.window)
        assertEquals(80..100, RecurringCadence.Quarterly.window)
        assertEquals(165..200, RecurringCadence.SemiAnnual.window)
        assertEquals(330..400, RecurringCadence.Annual.window)
    }

    @Test
    fun fitRequiresTwoGapsAndSixtyPercent() {
        assertTrue(RecurringCadence.Monthly.fitGaps(listOf(30, 31)))

        assertFalse(RecurringCadence.Monthly.fitGaps(listOf(30)))
        // 2 of 4 fit = 50%, below the 60% threshold.
        assertFalse(RecurringCadence.Monthly.fitGaps(listOf(30, 31, 60, 60)))
        // 3 of 5 fit = exactly 60%, accepted.
        assertTrue(RecurringCadence.Monthly.fitGaps(listOf(30, 60, 30, 60, 30)))
    }

    @Test
    fun bestFitPrefersTheMostFittingCadenceThenTheClosestMedian() {
        assertEquals(RecurringCadence.Weekly, RecurringCadence.bestFit(listOf(7, 7, 8)))
        assertEquals(RecurringCadence.Quarterly, RecurringCadence.bestFit(listOf(90, 92, 91)))
        assertNull(RecurringCadence.bestFit(listOf(19, 43, 33)))
    }

    @Test
    fun monthlyEquivalentNormalizesEveryCadence() {
        assertEquals(
            0,
            BigDecimal("100.00").compareTo(
                RecurringCadence.Monthly.monthlyEquivalent(BigDecimal("100")),
            ),
        )
        assertEquals(
            0,
            BigDecimal("3040.00").compareTo(
                RecurringCadence.Weekly.monthlyEquivalent(BigDecimal("700")),
            ),
        )
    }

    @Test
    fun monthEndAnchorClampsWithoutDrifting() {
        val anchor = LocalDate.of(2026, 1, 31)

        assertEquals(
            LocalDate.of(2026, 2, 28),
            RecurringCadence.Monthly.dueOnOrAfter(anchor, LocalDate.of(2026, 2, 1)),
        )
        assertEquals(
            LocalDate.of(2026, 3, 31),
            RecurringCadence.Monthly.dueOnOrAfter(anchor, LocalDate.of(2026, 3, 1)),
        )
        assertEquals(
            LocalDate.of(2026, 4, 30),
            RecurringCadence.Monthly.dueOnOrAfter(anchor, LocalDate.of(2026, 4, 1)),
        )
    }

    @Test
    fun nextOccurrenceIsStrictlyAfterTheGivenDate() {
        val anchor = LocalDate.of(2026, 1, 5)
        assertEquals(
            LocalDate.of(2026, 2, 5),
            RecurringCadence.Monthly.nextOccurrence(anchor, LocalDate.of(2026, 1, 5)),
        )
    }

    @Test
    fun occurrencesBetweenExpandsEveryMissedCycle() {
        val anchor = LocalDate.of(2026, 1, 5)

        assertEquals(
            listOf(LocalDate.of(2026, 2, 5), LocalDate.of(2026, 3, 5), LocalDate.of(2026, 4, 5)),
            RecurringCadence.Monthly.occurrencesBetween(
                anchor,
                LocalDate.of(2026, 2, 1),
                LocalDate.of(2026, 5, 1),
            ),
        )
        // The until bound is exclusive.
        assertEquals(
            listOf(LocalDate.of(2026, 2, 5)),
            RecurringCadence.Monthly.occurrencesBetween(
                anchor,
                LocalDate.of(2026, 2, 1),
                LocalDate.of(2026, 2, 6),
            ),
        )
        assertTrue(
            RecurringCadence.Monthly.occurrencesBetween(
                anchor,
                LocalDate.of(2026, 2, 1),
                LocalDate.of(2026, 2, 1),
            ).isEmpty()
        )
    }

    @Test
    fun occurrencesBetweenHandlesWeeklyMultipleTimes() {
        val occurrences = RecurringCadence.Weekly.occurrencesBetween(
            anchor = LocalDate.of(2026, 1, 5),
            from = LocalDate.of(2026, 1, 1),
            until = LocalDate.of(2026, 2, 1),
        )

        assertEquals(
            listOf(
                LocalDate.of(2026, 1, 5),
                LocalDate.of(2026, 1, 12),
                LocalDate.of(2026, 1, 19),
                LocalDate.of(2026, 1, 26),
            ),
            occurrences,
        )
    }

    @Test
    fun staleUsesTwoCyclesPerCadence() {
        val today = LocalDate.of(2026, 12, 7)

        assertFalse(RecurringCadence.Monthly.isStale(today.minusDays(60), today))
        assertTrue(RecurringCadence.Monthly.isStale(today.minusDays(61), today))
        assertTrue(RecurringCadence.Weekly.isStale(today.minusDays(15), today))
        assertFalse(RecurringCadence.Quarterly.isStale(today.minusDays(120), today))
    }

    @Test
    fun overdueOnlyWhenTheNextDateIsBeforeToday() {
        val today = LocalDate.of(2026, 12, 7)

        assertTrue(RecurringCadence.Monthly.isOverdue(today.minusDays(1), today))
        assertFalse(RecurringCadence.Monthly.isOverdue(today, today))
    }

    @Test
    fun storageKeyRoundTrips() {
        assertEquals(RecurringCadence.Monthly, RecurringCadence.fromKey("MONTHLY"))
        assertEquals(RecurringCadence.Custom(14), RecurringCadence.fromKey("CUSTOM:14"))
        assertEquals(RecurringCadence.Monthly, RecurringCadence.fromKey("nonsense"))
        assertEquals("CUSTOM:14", RecurringCadence.Custom(14).storageKey)
    }
}
