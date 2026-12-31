package com.danilkinkin.buckwheat.wealth

import com.danilkinkin.buckwheat.notifications.LEAD_DAYS
import com.danilkinkin.buckwheat.notifications.REMINDER_HOURS
import com.danilkinkin.buckwheat.notifications.ReminderPrefs
import com.danilkinkin.buckwheat.notifications.wealthReminderSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class WealthReminderPrefsTest {
    @Test
    fun defaultsAreSafe() {
        val prefs = ReminderPrefs()
        assertFalse(prefs.enabled)
        assertEquals(1, prefs.leadDays)
        assertEquals(9, prefs.hour)
        assertTrue(prefs.notifyPayments)
        assertTrue(prefs.notifyMonthClose)
    }

    @Test
    fun allowedOptionsAreStable() {
        assertEquals(listOf(1, 3, 7), LEAD_DAYS)
        assertEquals(listOf(8, 9, 12, 18, 20), REMINDER_HOURS)
    }

    @Test
    fun summaryRespectsLeadDaysForOverdue() {
        val month = YearMonth.of(2026, 4)
        val rows = listOf(
            Entry(month = month, group = Group.LOAN, id = 1, name = "Loan", plan = 1000, actual = 0, day = 1)
        )
        val (count, _) = wealthReminderSummary(rows, emptySet(), LocalDate.of(2026, 4, 10), 1)
        assertEquals(1, count)
    }
}
