package com.danilkinkin.buckwheat.analytics

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

// ── End-of-period spend forecast
// Projects total spend at end of current period based on daily average.
// Formula: current_total + (daily_average × days_remaining)
// All computation is deterministic Kotlin; the model only narrates the result.

data class SpendForecast(
    // Projected total spend at end of period
    val projectedTotal: Double,

    // Daily average spend rate
    val dailyAverage: Double,

    // Days remaining in period
    val daysRemaining: Int,

    // Confidence indicator (simple: based on number of days observed)
    val confidence: String,

    // Whether trend is up or down
    val trend: String
)

// ── Compute end-of-period spend forecast
// Uses existing Transaction data from Room database (filtered for SPENT type)
object SpendForecastCalculator {

    // Calculate forecast from a list of transactions (SPENT only)
    fun calculateForecast(
        transactions: List<Transaction>,
        endDate: LocalDate,
        currentDate: LocalDate = LocalDate.now()
    ): SpendForecast {
        // Filter for SPENT transactions only
        val spentTransactions = transactions.filter { it.type == TransactionType.SPENT }

        // Total spend so far
        val totalSpent = spentTransactions.sumOf { it.value.toDouble() }

        // Days elapsed so far
        val daysElapsed = ChronoUnit.DAYS.between(currentDate, endDate) + 1

        // Daily average
        val dailyAverage = if (daysElapsed > 0) totalSpent / daysElapsed else 0.0

        // Days remaining in period
        val daysRemaining = ChronoUnit.DAYS.between(currentDate, endDate).toInt()

        // Projected total at end of period
        val projectedTotal = totalSpent + (dailyAverage * daysRemaining)

        // Confidence based on observation period length
        val confidence = when {
            daysElapsed >= 30 -> "high"
            daysElapsed >= 7 -> "medium"
            else -> "low"
        }

        // Trend determination: compare recent daily average vs early period average
        val trend = determineTrend(spentTransactions, currentDate, endDate)

        return SpendForecast(
            projectedTotal = projectedTotal,
            dailyAverage = dailyAverage,
            daysRemaining = daysRemaining,
            confidence = confidence,
            trend = trend
        )
    }

    // Determine if spend trend is up or down
    private fun determineTrend(
        transactions: List<Transaction>,
        currentDate: LocalDate,
        endDate: LocalDate
    ): String {
        if (transactions.isEmpty()) return "stable"

        // Split transactions into early and late periods
        val sortedTransactions = transactions.sortedBy { -it.date.time.toLong() } // newest first
        val midPoint = sortedTransactions.size / 2
        val earlyPeriod = sortedTransactions.drop(midPoint).take(midPoint)
        val latePeriod = sortedTransactions.take(midPoint)

        val earlyAverage = if (earlyPeriod.isNotEmpty()) earlyPeriod.map { it.value.toDouble() }.average() else 0.0
        val lateAverage = if (latePeriod.isNotEmpty()) latePeriod.map { it.value.toDouble() }.average() else 0.0

        return if (earlyAverage > lateAverage * 1.05) {
            "down ~${((earlyAverage - lateAverage) / earlyAverage * 100).roundToInt()}%"
        } else if (lateAverage > earlyAverage * 1.05) {
            "up ~${((lateAverage - earlyAverage) / earlyAverage * 100).roundToInt()}%"
        } else {
            "stable"
        }
    }
}

// ── Period month forecast
// Forecast for a specific month given existing data
data class MonthForecast(
    // Month being forecast
    val month: YearMonth,

    // Projected total spend for the month
    val projectedTotal: Double,

    // Daily average for the month
    val dailyAverage: Double,

    // Confidence level
    val confidence: String
)

object MonthForecastCalculator {

    fun calculateMonthForecast(
        transactions: List<Transaction>,
        targetMonth: YearMonth,
        currentDate: LocalDate = LocalDate.now()
    ): MonthForecast {
        // Transactions within the target month
        val monthTransactions = transactions.filter { it ->
            YearMonth.from(it.date.toLocalDate()) == targetMonth && it.type == TransactionType.SPENT
        }

        val daysInMonth = targetMonth.lengthOfMonth()

        // Month start and end
        val monthStart = targetMonth.atDay(1)
        val monthEnd = targetMonth.atEndOfMonth()

        val monthExistingTransactions = transactions.filter { it ->
            it.date.toLocalDate() >= monthStart && it.date.toLocalDate() <= monthEnd && it.type == TransactionType.SPENT
        }

        val totalSoFar = monthExistingTransactions.sumOf { it.value.toDouble() }

        // Days elapsed from month start to current date
        val daysElapsed = ChronoUnit.DAYS.between(monthStart, currentDate) + 1
        val daysRemaining = daysInMonth - daysElapsed.toInt()

        val dailyAverage = if (daysElapsed > 0) totalSoFar / daysElapsed else 0.0
        val projectedTotal = totalSoFar + (dailyAverage * daysRemaining)

        val confidence = when {
            daysElapsed >= daysInMonth * 0.75 -> "high"
            daysElapsed >= daysInMonth * 0.5 -> "medium"
            else -> "low"
        }

        return MonthForecast(
            month = targetMonth,
            projectedTotal = projectedTotal,
            dailyAverage = dailyAverage,
            confidence = confidence
        )
    }
}