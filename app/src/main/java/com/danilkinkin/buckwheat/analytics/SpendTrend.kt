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

// ── Linear regression trend over daily spend (plan §10) ──────────────────────────────
// Spend is first bucketed into one total per calendar day. The regression x values are
// days since the first bucketed day, never transaction indexes, so several spends on one
// day (or empty days) cannot distort the slope. The rate is the fitted change across the
// observed span expressed as a percentage of the period's daily average, and both the
// direction and the rate string come from that same percentage (no scale-dependent
// absolute thresholds). All computation is deterministic Kotlin; the model only narrates.
data class SpendTrend(
    // Slope direction: "up", "down", or "stable"
    val direction: String,

    // Rate of change as percentage: "up ~X%" / "down ~X%" / "stable"
    val rate: String,

    // Fitted percentage change across the observed span (0 when stable or not computable)
    val ratePercent: Double,

    // Number of daily buckets used
    val pointCount: Int,

    // Raw slope (money per day); positive = up, negative = down
    val slope: Double,

    // Average daily spend over the whole requested period (empty days count as zero)
    val averageDaily: Double,
)

object SpendTrendCalculator {

    // Daily totals (SPENT only) for transactions inside [startDate, endDate], ascending.
    fun dailyTotals(
        transactions: List<Transaction>,
        startDate: LocalDate,
        endDate: LocalDate,
    ): List<Pair<LocalDate, Double>> {
        return transactions
            .asSequence()
            .filter { it.type == TransactionType.SPENT }
            .map { it.date.toLocalDate() to it.value.toDouble() }
            .filter { (day, _) -> day >= startDate && day <= endDate }
            .groupBy({ it.first }, { it.second })
            .entries
            .sortedBy { it.key }
            .map { (day, values) -> day to values.sum() }
    }

    fun computeTrend(
        transactions: List<Transaction>,
        startDate: LocalDate,
        endDate: LocalDate,
    ): SpendTrend {
        if (endDate < startDate) {
            return SpendTrend("stable", "stable", 0.0, 0, 0.0, 0.0)
        }

        val daily = dailyTotals(transactions, startDate, endDate)
        val spanDays = ChronoUnit.DAYS.between(startDate, endDate) + 1
        val sumY = daily.sumOf { it.second }
        val averageDaily = if (spanDays > 0) sumY / spanDays else 0.0

        if (daily.size < 2) {
            return SpendTrend(
                direction = "stable",
                rate = "stable",
                ratePercent = 0.0,
                pointCount = daily.size,
                slope = 0.0,
                averageDaily = averageDaily,
            )
        }

        val firstDay = daily.first().first.toEpochDay()
        val xVals = DoubleArray(daily.size) { (daily[it].first.toEpochDay() - firstDay).toDouble() }
        val yVals = DoubleArray(daily.size) { daily[it].second }
        val n = daily.size

        val sumX = xVals.sum()
        val sumXY = xVals.indices.sumOf { i -> xVals[i] * yVals[i] }
        val sumX2 = xVals.indices.sumOf { i -> xVals[i] * xVals[i] }
        val denominator = n * sumX2 - sumX * sumX
        val slope = if (abs(denominator) > 1e-10) {
            (n * sumXY - sumX * sumY) / denominator
        } else {
            0.0
        }

        val observedSpan = xVals.last() - xVals.first()
        val totalChange = slope * observedSpan
        val ratePercent = if (averageDaily == 0.0) 0.0 else totalChange / averageDaily * 100.0

        val direction = when {
            ratePercent > 5.0 -> "up"
            ratePercent < -5.0 -> "down"
            else -> "stable"
        }
        val rate = when (direction) {
            "up" -> "up ~${ratePercent.roundToInt()}%"
            "down" -> "down ~${(-ratePercent).roundToInt()}%"
            else -> "stable"
        }

        return SpendTrend(
            direction = direction,
            rate = rate,
            ratePercent = if (direction == "stable") 0.0 else ratePercent,
            pointCount = n,
            slope = slope,
            averageDaily = averageDaily,
        )
    }

    // Compute trend over the last [lookbackDays] days including today.
    fun computeRecentTrend(
        transactions: List<Transaction>,
        lookbackDays: Int,
    ): SpendTrend {
        val endDate = LocalDate.now()
        val startDate = endDate.minusDays((lookbackDays - 1).coerceAtLeast(0).toLong())
        return computeTrend(transactions, startDate, endDate)
    }
}
