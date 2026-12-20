package com.danilkinkin.buckwheat.data.entities

import com.danilkinkin.buckwheat.data.recurring.RecurringCadence
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class RecurringTemplateTest {

    private val today = LocalDate.of(2026, 12, 7)

    private fun template(
        dayOfMonth: Int = 5,
        enabled: Boolean = true,
        state: RecurringTemplateState = RecurringTemplateState.ACTIVE,
        cadence: RecurringCadence = RecurringCadence.Monthly,
        anchorDate: LocalDate? = null,
        nextPaymentDate: LocalDate? = null,
    ) = RecurringTemplate(
        amount = BigDecimal("499.00"),
        comment = "Gym",
        dayOfMonth = dayOfMonth,
        enabled = enabled,
        cadence = cadence.storageKey,
        anchorDate = anchorDate?.toDate(),
        nextPaymentDate = nextPaymentDate?.toDate(),
        state = state,
    )

    @Test
    fun effectiveActiveNeedsEnabledAndActiveState() {
        assertTrue(template().isEffectivelyActive)
        assertFalse(template(enabled = false).isEffectivelyActive)
        assertFalse(template(state = RecurringTemplateState.HIDDEN).isEffectivelyActive)
    }

    @Test
    fun nextPaymentDateFallsBackToDayOfMonth() {
        // Today is the 7th, so a day-5 template is due on the 5th of next month.
        assertEquals(
            LocalDate.of(2027, 1, 5),
            template(dayOfMonth = 5).resolvedNextPaymentDate(today),
        )
    }

    @Test
    fun nextPaymentDateFallsBackToTheAnchorForNonMonthlyCadences() {
        assertEquals(
            LocalDate.of(2026, 12, 8),
            template(
                cadence = RecurringCadence.Weekly,
                anchorDate = LocalDate.of(2026, 12, 1),
            ).resolvedNextPaymentDate(today),
        )
    }

    @Test
    fun storedNextPaymentDateWins() {
        assertEquals(
            LocalDate.of(2027, 3, 1),
            template(nextPaymentDate = LocalDate.of(2027, 3, 1))
                .resolvedNextPaymentDate(today),
        )
    }

    @Test
    fun phaseAnchorPrefersStoredDates() {
        assertEquals(
            LocalDate.of(2026, 12, 1),
            template(anchorDate = LocalDate.of(2026, 12, 1)).phaseAnchor(today),
        )
        assertEquals(
            LocalDate.of(2027, 1, 1),
            template(nextPaymentDate = LocalDate.of(2027, 1, 1)).phaseAnchor(today),
        )
    }

    @Test
    fun reminderUsesStoredDateOrTheExactDayOfMonth() {
        assertTrue(template(nextPaymentDate = today).isDueForReminder(today))
        assertTrue(template(nextPaymentDate = today.minusDays(3)).isDueForReminder(today))
        assertFalse(template(nextPaymentDate = today.plusDays(1)).isDueForReminder(today))
        // Legacy rows have no stored date: only the exact day-of-month is a reminder.
        assertTrue(template(dayOfMonth = today.dayOfMonth).isDueForReminder(today))
        assertFalse(template(dayOfMonth = today.dayOfMonth - 1).isDueForReminder(today))
    }

    @Test
    fun phaseAnchorKeepsTheThirtyFirstAcrossShortMonths() {
        val anchor = template(dayOfMonth = 31).phaseAnchor(LocalDate.of(2026, 2, 10))

        // February cannot hold the 31st, so the anchor comes from the last month that can.
        assertEquals(LocalDate.of(2026, 1, 31), anchor)
        assertEquals(
            listOf(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31)),
            RecurringCadence.Monthly.occurrencesBetween(
                anchor,
                LocalDate.of(2026, 2, 1),
                LocalDate.of(2026, 4, 1),
            ),
        )
    }
}
