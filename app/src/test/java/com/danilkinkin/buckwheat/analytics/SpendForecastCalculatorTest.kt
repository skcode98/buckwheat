package com.danilkinkin.buckwheat.analytics

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

class SpendForecastCalculatorTest {

    private fun tx(day: LocalDate, amount: String, type: TransactionType = TransactionType.SPENT): Transaction =
        Transaction(type = type, value = BigDecimal(amount), date = day.toDate())

    private val start = LocalDate.of(2026, 8, 1)
    private val finish = LocalDate.of(2026, 8, 31)
    private val today = LocalDate.of(2026, 8, 10)

    private fun assertAmount(expected: String, actual: BigDecimal) {
        assertEquals(0, BigDecimal(expected).compareTo(actual))
    }

    @Test
    fun projectsUsingElapsedDaysNotRemainingDays() {
        // 600 spent in the first 10 days of a 31 day period -> 60/day * 31 = 1860.
        val forecast = SpendForecastCalculator.calculateForecast(
            transactions = listOf(tx(start, "600")),
            periodStart = start,
            endDate = finish,
            currentDate = today,
        )

        assertEquals(10L, forecast.daysElapsed)
        assertEquals(21L, forecast.daysRemaining)
        assertEquals(31L, forecast.totalDays)
        assertAmount("1860.00", forecast.projectedTotal)
        assertAmount("60.00", forecast.dailyAverage)
        assertAmount("600.00", forecast.spentSoFar)
        assertEquals("medium", forecast.confidence)
        // The confidence range brackets the projection and never starts below what is spent.
        assertTrue(forecast.projectedLow <= forecast.projectedTotal)
        assertTrue(forecast.projectedHigh >= forecast.projectedTotal)
        assertTrue(forecast.projectedLow >= forecast.spentSoFar)
    }

    @Test
    fun noSpendProjectsZero() {
        val forecast = SpendForecastCalculator.calculateForecast(
            transactions = emptyList(),
            periodStart = start,
            endDate = finish,
            currentDate = today,
        )

        assertAmount("0.00", forecast.projectedTotal)
        assertAmount("0.00", forecast.projectedLow)
        assertAmount("0.00", forecast.projectedHigh)
        assertEquals("stable", forecast.trend)
    }

    @Test
    fun currentDateBeforePeriodStartClampsToFirstDay() {
        val forecast = SpendForecastCalculator.calculateForecast(
            transactions = listOf(tx(start, "31")),
            periodStart = start,
            endDate = finish,
            currentDate = LocalDate.of(2026, 7, 20),
        )

        assertEquals(1L, forecast.daysElapsed)
        assertAmount("961.00", forecast.projectedTotal)
    }

    @Test
    fun currentDateAfterPeriodEndClampsToLastDay() {
        val forecast = SpendForecastCalculator.calculateForecast(
            transactions = listOf(tx(start, "310")),
            periodStart = start,
            endDate = finish,
            currentDate = LocalDate.of(2026, 9, 15),
        )

        assertEquals(31L, forecast.daysElapsed)
        assertEquals(0L, forecast.daysRemaining)
        assertAmount("310.00", forecast.projectedTotal)
        assertEquals("high", forecast.confidence)
    }

    @Test
    fun spendsAfterTodayAreNotCountedInAverage() {
        val forecast = SpendForecastCalculator.calculateForecast(
            transactions = listOf(tx(start, "600"), tx(finish, "9999")),
            periodStart = start,
            endDate = finish,
            currentDate = today,
        )

        assertAmount("600.00", forecast.spentSoFar)
        assertAmount("1860.00", forecast.projectedTotal)
    }

    @Test
    fun monthForecastForCurrentMonth() {
        val forecast = MonthForecastCalculator.calculateMonthForecast(
            transactions = listOf(tx(start, "600")),
            targetMonth = YearMonth.of(2026, 8),
            currentDate = today,
        )

        assertEquals(10L, forecast.daysElapsed)
        assertEquals(21L, forecast.daysRemaining)
        assertAmount("1860.00", forecast.projectedTotal)
    }

    @Test
    fun monthForecastForFutureMonthIsZeroWithLowConfidence() {
        val forecast = MonthForecastCalculator.calculateMonthForecast(
            transactions = listOf(tx(start, "600")),
            targetMonth = YearMonth.of(2026, 9),
            currentDate = today,
        )

        assertAmount("0.00", forecast.projectedTotal)
        assertEquals(0L, forecast.daysElapsed)
        assertEquals(30L, forecast.daysRemaining)
        assertEquals("low", forecast.confidence)
    }

    @Test
    fun monthForecastForPastMonthUsesFullMonth() {
        val forecast = MonthForecastCalculator.calculateMonthForecast(
            transactions = listOf(tx(LocalDate.of(2026, 7, 5), "310")),
            targetMonth = YearMonth.of(2026, 7),
            currentDate = today,
        )

        assertEquals(31L, forecast.daysElapsed)
        assertEquals(0L, forecast.daysRemaining)
        assertAmount("310.00", forecast.projectedTotal)
    }
}
