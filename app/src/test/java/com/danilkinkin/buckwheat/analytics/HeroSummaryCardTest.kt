package com.danilkinkin.buckwheat.analytics

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toDate
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroSummaryCardTest {
    private val day = LocalDate.of(2026, 3, 10)

    private fun spend(amount: String, date: LocalDate) = Transaction(
        type = TransactionType.SPENT,
        value = BigDecimal(amount),
        date = date.toDate(),
    )

    @Test
    fun emptySpendsStillFillEveryDayOfTheRange() {
        val bars = dailySpendBars(emptyList(), day, day.plusDays(2))

        assertEquals(
            listOf(day, day.plusDays(1), day.plusDays(2)),
            bars.map { it.date },
        )
        assertTrue(bars.all { it.amount.compareTo(BigDecimal.ZERO) == 0 })
    }

    @Test
    fun sameDaySpendsAreSummedAndOtherTypesIgnored() {
        val bars = dailySpendBars(
            spends = listOf(
                spend("12.50", day),
                spend("7.50", day),
                Transaction(
                    type = TransactionType.INCOME,
                    value = BigDecimal("1000"),
                    date = day.toDate(),
                ),
            ),
            start = day,
            end = day,
        )

        assertEquals(1, bars.size)
        assertEquals(BigDecimal("20.00"), bars.single().amount)
    }

    @Test
    fun longRangeKeepsOnlyTheMostRecentDays() {
        val end = day.plusDays(40)
        val bars = dailySpendBars(emptyList(), day, end, maxDays = 31)

        assertEquals(31, bars.size)
        assertEquals(end.minusDays(30), bars.first().date)
        assertEquals(end, bars.last().date)
    }

    @Test
    fun reversedRangeProducesNoBars() {
        assertEquals(emptyList<DailySpendBar>(), dailySpendBars(emptyList(), day, day.minusDays(1)))
    }

    @Test
    fun nonPositiveMaxDaysProducesNoBars() {
        assertEquals(
            emptyList<DailySpendBar>(),
            dailySpendBars(emptyList(), day, day, maxDays = 0),
        )
    }
}
