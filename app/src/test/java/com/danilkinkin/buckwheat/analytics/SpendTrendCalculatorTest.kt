package com.danilkinkin.buckwheat.analytics

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class SpendTrendCalculatorTest {

    private fun tx(day: LocalDate, amount: String, type: TransactionType = TransactionType.SPENT): Transaction =
        Transaction(type = type, value = BigDecimal(amount), date = day.toDate())

    private val start = LocalDate.of(2026, 8, 1)
    private val end = LocalDate.of(2026, 8, 7)

    @Test
    fun risingDailySpendIsUp() {
        val txs = (0..6).map { offset -> tx(start.plusDays(offset.toLong()), "${(offset + 1) * 10}") }
        val trend = SpendTrendCalculator.computeTrend(txs, start, end)

        assertEquals("up", trend.direction)
        assertEquals(7, trend.pointCount)
        assertEquals(40.0, trend.averageDaily, 0.001)
        assertEquals(150.0, trend.ratePercent, 0.001)
        assertEquals("up ~150%", trend.rate)
    }

    @Test
    fun fallingDailySpendIsDown() {
        val txs = (0..6).map { offset -> tx(start.plusDays(offset.toLong()), "${(7 - offset) * 10}") }
        val trend = SpendTrendCalculator.computeTrend(txs, start, end)

        assertEquals("down", trend.direction)
        assertEquals(-150.0, trend.ratePercent, 0.001)
        assertEquals("down ~150%", trend.rate)
    }

    @Test
    fun flatDailySpendIsStable() {
        val txs = (0..6).map { offset -> tx(start.plusDays(offset.toLong()), "25") }
        val trend = SpendTrendCalculator.computeTrend(txs, start, end)

        assertEquals("stable", trend.direction)
        assertEquals(0.0, trend.ratePercent, 0.001)
    }

    @Test
    fun multipleSpendsOnOneDayAreBucketedTogether() {
        val txs = listOf(
            tx(start, "5"),
            tx(start, "5"),
            tx(start.plusDays(1), "20"),
        )
        val trend = SpendTrendCalculator.computeTrend(txs, start, start.plusDays(1))

        // Buckets are [10, 20]: slope 10/day, average 15/day, fitted change 10 -> +66.7%.
        assertEquals(2, trend.pointCount)
        assertEquals("up", trend.direction)
        assertEquals(66.6667, trend.ratePercent, 0.001)
    }

    @Test
    fun singleDayIsStableWithOnePoint() {
        val trend = SpendTrendCalculator.computeTrend(listOf(tx(start, "42")), start, end)

        assertEquals("stable", trend.direction)
        assertEquals(1, trend.pointCount)
        assertEquals(6.0, trend.averageDaily, 0.001)
    }

    @Test
    fun emptyRangeIsStableAndNeverNaN() {
        val trend = SpendTrendCalculator.computeTrend(emptyList(), start, end)

        assertEquals("stable", trend.direction)
        assertEquals(0, trend.pointCount)
        assertEquals(0.0, trend.averageDaily, 0.001)
        assertFalse(trend.rate.contains("NaN"))
    }

    @Test
    fun zeroSpendDaysDoNotProduceNaNPercent() {
        val txs = listOf(tx(start, "0"), tx(start.plusDays(3), "0"))
        val trend = SpendTrendCalculator.computeTrend(txs, start, end)

        assertEquals("stable", trend.direction)
        assertEquals(0.0, trend.ratePercent, 0.001)
        assertTrue(trend.ratePercent.isFinite())
    }

    @Test
    fun incomeIsIgnored() {
        val txs = listOf(
            tx(start, "10"),
            tx(start.plusDays(1), "1000", TransactionType.INCOME),
            tx(start.plusDays(2), "30"),
        )
        val trend = SpendTrendCalculator.computeTrend(txs, start, start.plusDays(2))

        assertEquals(2, trend.pointCount)
        assertEquals("up", trend.direction)
    }
}
