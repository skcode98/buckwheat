package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toDate
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LeftoverLogTest {
    private val today = LocalDate.of(2026, 12, 18)

    private fun spend(value: String, daysAgo: Long): Transaction = Transaction(
        type = TransactionType.SPENT,
        value = BigDecimal(value),
        date = today.minusDays(daysAgo).toDate(),
    )

    private fun build(spends: List<Transaction>, dailyBudget: String = "200") = buildLeftoverLog(
        dailyBudget = BigDecimal(dailyBudget),
        spends = spends,
        startDate = today.minusDays(2).toDate(),
        today = today.toDate(),
    )

    private fun assertAmount(expected: String, actual: BigDecimal) {
        assertEquals(0, BigDecimal(expected).compareTo(actual))
    }

    @Test
    fun logsEveryPastDayUpToToday() {
        val log = build(emptyList())

        assertEquals(3, log.days.size)
        assertTrue(log.days.none { it.date.after(today.toDate()) })
        assertAmount("600", log.total)
    }

    @Test
    fun overspentDayLogsZeroNotNegative() {
        val log = build(listOf(spend("250", daysAgo = 1)))

        assertAmount("250", log.days[1].spent)
        assertAmount("0", log.days[1].leftover)
        // 200 (day 1) + 0 (overspent) + 200 (today) = 400, never negative.
        assertAmount("400", log.total)
    }

    @Test
    fun zeroSpendDayLogsTheWholeDailyBudget() {
        val log = build(listOf(spend("50", daysAgo = 0)))

        assertAmount("200", log.days[0].leftover)
        assertAmount("200", log.days[1].leftover)
        assertAmount("150", log.days[2].leftover)
    }

    @Test
    fun sumsMultipleSpendsOfOneDay() {
        val log = build(listOf(spend("30", daysAgo = 2), spend("20", daysAgo = 2)))

        assertAmount("50", log.days[0].spent)
        assertAmount("150", log.days[0].leftover)
    }

    @Test
    fun ignoresIncomeMarkersAndFutureSpends() {
        val log = build(
            listOf(
                Transaction(type = TransactionType.INCOME, value = BigDecimal("500"), date = today.toDate()),
                spend("100", daysAgo = -1), // tomorrow - outside the log
            ),
        )

        assertAmount("600", log.total)
        assertEquals(3, log.days.size)
    }

    @Test
    fun emptyWhenStartIsAfterToday() {
        val log = buildLeftoverLog(
            dailyBudget = BigDecimal("200"),
            spends = emptyList(),
            startDate = today.plusDays(1).toDate(),
            today = today.toDate(),
        )

        assertTrue(log.days.isEmpty())
        assertAmount("0", log.total)
    }
}
