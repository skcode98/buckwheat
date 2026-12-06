package com.danilkinkin.buckwheat.analytics

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

// java.util.Date -> LocalDate (system zone); shared by analytics calculators in this package
fun java.util.Date.toLocalDate(): LocalDate =
    toInstant().atZone(ZoneId.systemDefault()).toLocalDate()

// ── Linear regression trend analysis over daily spend
// Computes least-squares slope over a period of spends.
// Result expressed as "up/down ~X% per period" for UI display.
// All computation is deterministic Kotlin; model only narrates.

data class SpendTrend(
    // Slope direction: "up", "down", or "stable"
    val direction: String,

    // Rate of change as percentage: "up ~X%" or "down ~X%"
    val rate: String,

    // Number of data points used
    val pointCount: Int,

    // Raw slope value (positive = up, negative = down)
    val slope: Double,

    // Average daily spend over the period
    val averageDaily: Double
)

object SpendTrendCalculator {

    // Compute linear regression trend over transactions (SPENT only) within a date range
    fun computeTrend(
        transactions: List<Transaction>,
        startDate: LocalDate,
        endDate: LocalDate
    ): SpendTrend {
        // Filter for SPEND transactions only within the date range
        val periodTransactions = transactions.filter { it ->
            it.date.toLocalDate() >= startDate && it.date.toLocalDate() <= endDate && it.type == TransactionType.SPENT
        }

        val n = periodTransactions.size
        if (n < 2) {
            return SpendTrend(
                direction = "stable",
                rate = "stable",
                pointCount = n,
                slope = 0.0,
                averageDaily = if (periodTransactions.isEmpty()) 0.0 else periodTransactions.map { it.value.toDouble() }.average()
            )
        }

        // Extract x (day index) and y (amount) pairs
        // Use days since start as x values
        val xVals = DoubleArray(n) { it.toDouble() }
        val yVals = DoubleArray(n) { periodTransactions[it].value.toDouble() }

        // Compute linear regression (least-squares)
        // slope = (n * Σ(xy) - Σx * Σy) / (n * Σ(x²) - (Σx)²)
        // intercept = (Σy - slope * Σx) / n

        val sumX = xVals.sum()
        val sumY = yVals.sum()
        val sumXY = xVals.indices.sumOf { i -> xVals[i] * yVals[i] }
        val sumX2 = xVals.indices.sumOf { i -> xVals[i] * xVals[i] }

        val denominator = n * sumX2 - sumX * sumX
        val slope = if (abs(denominator) > 1e-10) {
            (n * sumXY - sumX * sumY) / denominator
        } else {
            0.0
        }

        // Average y
        val averageDaily = sumY / n

        // Determine direction and rate
        val direction = when {
            slope > 0.1 -> "up"
            slope < -0.1 -> "down"
            else -> "stable"
        }

        // Rate as percentage change over the period
        // Convert slope (per day) to total period change
        val periodLength = n - 1 // days spanned
        val totalChange = slope * periodLength
        val rate = when {
            slope > 0.05 -> "up ~${(totalChange / abs(averageDaily) * 100).roundToInt()}%"
            slope < -0.05 -> "down ~${((-totalChange) / abs(averageDaily) * 100).roundToInt()}%"
            else -> "stable"
        }

        return SpendTrend(
            direction = direction,
            rate = rate,
            pointCount = n,
            slope = slope,
            averageDaily = averageDaily
        )
    }

    // Compute trend over last N days (e.g., last 7 days, last 30 days)
    fun computeRecentTrend(
        transactions: List<Transaction>,
        lookbackDays: Int
    ): SpendTrend {
        val endDate = LocalDate.now()
        val startDate = endDate.minusDays(lookbackDays.toLong())
        return computeTrend(transactions, startDate, endDate)
    }
}