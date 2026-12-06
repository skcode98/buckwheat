package com.danilkinkin.buckwheat.analytics

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.sqrt

// ── End-of-period spend forecast (plan §10) ──────────────────────────────────────────
// Same daily-average formula as the canonical wallet/SpendForecast.kt:
// projectedTotal = (spentSoFar / elapsedDays) * totalDays, with money kept in BigDecimal.
// On top of that single number a confidence *range* is reported (never a bare number):
// the daily totals' standard deviation scaled by sqrt(daysRemaining) widens the range the
// longer the unobserved remainder is. All arithmetic is deterministic Kotlin.
data class SpendForecast(
    // Projected total spend at the end of the period (best estimate)
    val projectedTotal: BigDecimal,

    // Lower bound of the projection range if the remaining days run below average
    val projectedLow: BigDecimal,

    // Upper bound of the projection range if the remaining days run above average
    val projectedHigh: BigDecimal,

    // Average daily spend over the elapsed part of the period
    val dailyAverage: BigDecimal,

    // Spend accumulated in the elapsed part of the period
    val spentSoFar: BigDecimal,

    val daysElapsed: Long,
    val daysRemaining: Long,
    val totalDays: Long,

    // "high" / "medium" / "low", from how much of the period has been observed
    val confidence: String,

    // Trend over the elapsed part, e.g. "up ~12%" (see SpendTrendCalculator)
    val trend: String,
)

object SpendForecastCalculator {

    fun calculateForecast(
        transactions: List<Transaction>,
        periodStart: LocalDate,
        endDate: LocalDate,
        currentDate: LocalDate = LocalDate.now(),
    ): SpendForecast {
        if (endDate < periodStart) {
            return SpendForecast(
                projectedTotal = BigDecimal.ZERO,
                projectedLow = BigDecimal.ZERO,
                projectedHigh = BigDecimal.ZERO,
                dailyAverage = BigDecimal.ZERO,
                spentSoFar = BigDecimal.ZERO,
                daysElapsed = 0,
                daysRemaining = 0,
                totalDays = 0,
                confidence = "low",
                trend = "stable",
            )
        }

        val clampedCurrent = currentDate.coerceIn(periodStart, endDate)
        val daysElapsed = ChronoUnit.DAYS.between(periodStart, clampedCurrent) + 1
        val totalDays = ChronoUnit.DAYS.between(periodStart, endDate) + 1
        val daysRemaining = totalDays - daysElapsed

        val spentSoFar = transactions
            .filter { it.type == TransactionType.SPENT }
            .filter { tx -> tx.date.toLocalDate() in periodStart..clampedCurrent }
            .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }

        val dailyAverage = spentSoFar.divide(daysElapsed.toBigDecimal(), 4, RoundingMode.HALF_UP)
        val projectedTotal = dailyAverage
            .multiply(totalDays.toBigDecimal())
            .setScale(2, RoundingMode.HALF_UP)

        // Confidence range from the observed daily totals (empty days count as zero spend).
        val dailyTotals = SpendTrendCalculator.dailyTotals(transactions, periodStart, clampedCurrent)
            .associate { it.first to it.second }
        val dailySeries = (0 until daysElapsed).map { offset ->
            dailyTotals[periodStart.plusDays(offset)] ?: 0.0
        }
        val mean = dailySeries.average()
        val variance = if (dailySeries.isEmpty()) 0.0 else dailySeries.sumOf { (it - mean) * (it - mean) } / dailySeries.size
        val margin = sqrt(variance) * sqrt(daysRemaining.coerceAtLeast(0).toDouble())
        val projectedLow = projectedTotal.subtract(BigDecimal.valueOf(margin))
            .max(spentSoFar)
            .max(BigDecimal.ZERO)
            .setScale(2, RoundingMode.HALF_UP)
        val projectedHigh = projectedTotal.add(BigDecimal.valueOf(margin))
            .coerceAtLeast(projectedTotal)
            .setScale(2, RoundingMode.HALF_UP)

        // Confidence follows how much of the period has actually been observed, not an
        // absolute day count (a finished 7-day period is fully observed). "High" also
        // needs at least 3 distinct spending days so one big transaction cannot qualify.
        val elapsedFraction = if (totalDays > 0) daysElapsed.toDouble() / totalDays.toDouble() else 0.0
        val distinctSpendingDays = dailySeries.count { it > 0.0 }
        val confidence = when {
            daysRemaining == 0L -> "high"
            elapsedFraction >= 0.8 && distinctSpendingDays >= 3 -> "high"
            elapsedFraction >= 0.4 -> "medium"
            else -> "low"
        }

        val trend = SpendTrendCalculator
            .computeTrend(transactions, periodStart, clampedCurrent)
            .rate

        return SpendForecast(
            projectedTotal = projectedTotal,
            projectedLow = projectedLow,
            projectedHigh = projectedHigh,
            dailyAverage = dailyAverage.setScale(2, RoundingMode.HALF_UP),
            spentSoFar = spentSoFar.setScale(2, RoundingMode.HALF_UP),
            daysElapsed = daysElapsed,
            daysRemaining = daysRemaining,
            totalDays = totalDays,
            confidence = confidence,
            trend = trend,
        )
    }
}

// ── Forecast for one calendar month ──────────────────────────────────────────────────
data class MonthForecast(
    val month: YearMonth,
    val projectedTotal: BigDecimal,
    val dailyAverage: BigDecimal,
    val daysElapsed: Long,
    val daysRemaining: Long,
    val confidence: String,
)

object MonthForecastCalculator {

    fun calculateMonthForecast(
        transactions: List<Transaction>,
        targetMonth: YearMonth,
        currentDate: LocalDate = LocalDate.now(),
    ): MonthForecast {
        val monthStart = targetMonth.atDay(1)
        val monthEnd = targetMonth.atEndOfMonth()

        // A month that has not started yet has nothing to project from.
        if (currentDate < monthStart) {
            return MonthForecast(
                month = targetMonth,
                projectedTotal = BigDecimal.ZERO,
                dailyAverage = BigDecimal.ZERO,
                daysElapsed = 0,
                daysRemaining = targetMonth.lengthOfMonth().toLong(),
                confidence = "low",
            )
        }

        // Past months are fully elapsed; the current month clamps to today inside
        // calculateForecast, so elapsed/remaining can never go negative here.
        val forecast = SpendForecastCalculator.calculateForecast(
            transactions = transactions,
            periodStart = monthStart,
            endDate = monthEnd,
            currentDate = currentDate,
        )
        return MonthForecast(
            month = targetMonth,
            projectedTotal = forecast.projectedTotal,
            dailyAverage = forecast.dailyAverage,
            daysElapsed = forecast.daysElapsed,
            daysRemaining = forecast.daysRemaining,
            confidence = forecast.confidence,
        )
    }
}
