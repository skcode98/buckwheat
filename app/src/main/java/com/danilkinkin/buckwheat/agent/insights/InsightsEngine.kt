package com.danilkinkin.buckwheat.agent.insights

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.analytics.SpendForecastCalculator
import com.danilkinkin.buckwheat.agent.tools.SpendAggregator
import com.danilkinkin.buckwheat.agent.tools.toLocalDate
import com.danilkinkin.buckwheat.data.categories.MerchantCategoryMemory
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// Proactive, deterministic insights computed on-device from the user's own transactions.
// No model involved: every number here is Kotlin arithmetic over Room rows.
data class Insight(
    val kind: Kind,
    val title: String,
    val body: String,
) {
    enum class Kind { ANOMALY, PRICE_RISE, DIGEST }
}

object InsightsEngine {

    // Single spends in the last week larger than 2x the average daily spend of the last 30 days.
    fun anomalies(transactions: List<Transaction>, today: LocalDate, maxCount: Int = 2): List<Insight> {
        val spends = SpendAggregator.spends(transactions)
        val windowStart = today.minusDays(29)
        val monthSpends = spends.filter { tx ->
            val day = tx.date.toLocalDate()
            !day.isBefore(windowStart) && !day.isAfter(today)
        }
        if (monthSpends.isEmpty()) return emptyList()
        // Average over days that actually had spend, not the whole 30-day window:
        // a single purchase in an otherwise quiet month is not "unusual", but dividing
        // by 30 made almost any single spend look like 2x the daily average.
        val activeDays = monthSpends.map { it.date.toLocalDate() }.distinct().size.coerceAtLeast(1)
        val dailyAverage = SpendAggregator.total(monthSpends)
            .divide(BigDecimal(activeDays), 4, RoundingMode.HALF_UP)
        if (dailyAverage <= BigDecimal.ZERO) return emptyList()
        val threshold = dailyAverage.multiply(BigDecimal(2))
        val weekStart = today.minusDays(6)
        return monthSpends
            .filter { tx ->
                val day = tx.date.toLocalDate()
                !day.isBefore(weekStart) && tx.value > threshold
            }
            .sortedByDescending { it.value }
            .take(maxCount.coerceAtLeast(1))
            .map { tx ->
                Insight(
                    kind = Insight.Kind.ANOMALY,
                    title = "Unusual spend",
                    body = "${tx.comment.ifBlank { "Spend" }} ${money(tx.value)} on ${tx.date.toLocalDate()} " +
                        "is more than twice your daily average of ${money(dailyAverage)}.",
                )
            }
    }

    // Same merchant repeatedly charged more: latest amount >10% above the median of earlier ones.
    fun priceRises(transactions: List<Transaction>, maxCount: Int = 3): List<Insight> {
        val spends = SpendAggregator.spends(transactions)
        val byMerchant = spends
            .groupBy { MerchantCategoryMemory.normalizeMerchant(it.comment) }
            .filterKeys { it.isNotBlank() }
        val rises = byMerchant.values.mapNotNull { txs ->
            if (txs.size < 3) return@mapNotNull null
            val sorted = txs.sortedBy { it.date.time }
            val latest = sorted.last()
            val earlier = sorted.dropLast(1).map { it.value }.sorted()
            val median = earlier[earlier.size / 2]
            if (median <= BigDecimal.ZERO) return@mapNotNull null
            val threshold = median.multiply(BigDecimal("1.10"))
            if (latest.value <= threshold) return@mapNotNull null
            val pct = latest.value.subtract(median).divide(median, 4, RoundingMode.HALF_UP)
                .multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP)
            Triple(latest, median, pct)
        }.sortedByDescending { it.third }
        return rises.take(maxCount.coerceAtLeast(1)).map { (latest, median, pct) ->
            Insight(
                kind = Insight.Kind.PRICE_RISE,
                title = "Price rise detected",
                body = "${latest.comment.trim()} went up ${pct}% to ${money(latest.value)} " +
                    "(was ${money(median)}).",
            )
        }
    }

    // Spent this calendar week vs the pace needed to stay inside the period budget.
    fun weeklyDigest(
        transactions: List<Transaction>,
        budget: BigDecimal?,
        periodStart: LocalDate?,
        today: LocalDate,
        periodFinish: LocalDate? = null,
    ): Insight? {
        val monday = today.minusDays(today.dayOfWeek.value - 1L)
        val weekSpends = SpendAggregator.spends(transactions).filter { tx ->
            val day = tx.date.toLocalDate()
            !day.isBefore(monday) && !day.isAfter(today)
        }
        val weekTotal = SpendAggregator.total(weekSpends)
        if (weekTotal <= BigDecimal.ZERO) return null
        val periodSpent = if (periodStart != null) {
            SpendAggregator.total(SpendAggregator.spends(transactions).filter { tx ->
                !tx.date.toLocalDate().isBefore(periodStart)
            })
        } else {
            weekTotal
        }
        val budgetText = budget?.let { " of a ${money(it)} period budget" } ?: ""
        val daysElapsed = if (periodStart != null) {
            ChronoUnit.DAYS.between(periodStart, today) + 1
        } else {
            1
        }
        val paceText = if (budget != null && periodStart != null && daysElapsed > 0) {
            // Real period length when the finish is known; 30 is only a fallback.
            val totalDays = periodFinish?.let {
                (ChronoUnit.DAYS.between(periodStart, it) + 1).coerceAtLeast(daysElapsed)
            } ?: 30L
            val expected = budget.multiply(BigDecimal(daysElapsed))
                .divide(BigDecimal(totalDays), 2, RoundingMode.HALF_UP)
            if (periodSpent > expected) {
                " You are ahead of pace (${money(periodSpent)} spent vs about ${money(expected)} expected by now)."
            } else {
                " You are within pace (${money(periodSpent)} spent vs about ${money(expected)} expected by now)."
            }
        } else {
            ""
        }
        return Insight(
            kind = Insight.Kind.DIGEST,
            title = "Weekly summary",
            body = "You spent ${money(weekTotal)} this week$budgetText.$paceText",
        )
    }

    // End-of-period pace check: once at least 30% of the period has elapsed, project the
    // total with the M5 forecast and warn when it overshoots the budget.
    fun forecastAlert(
        transactions: List<Transaction>,
        budget: BigDecimal?,
        periodStart: LocalDate?,
        periodFinish: LocalDate?,
        today: LocalDate,
    ): Insight? {
        if (budget == null || periodStart == null || periodFinish == null) return null
        if (budget <= BigDecimal.ZERO || periodFinish.isBefore(periodStart)) return null
        // A finished period must not keep warning "at the current pace".
        if (today.isAfter(periodFinish)) return null
        val totalDays = ChronoUnit.DAYS.between(periodStart, periodFinish) + 1
        val elapsedDays = ChronoUnit.DAYS.between(periodStart, today) + 1
        if (elapsedDays < 3 || elapsedDays * 100 < totalDays * 30) return null
        val forecast = SpendForecastCalculator.calculateForecast(
            transactions, periodStart, periodFinish, today,
        )
        if (forecast.confidence.equals("low", ignoreCase = true)) return null
        if (forecast.projectedTotal <= budget) return null
        val over = forecast.projectedTotal - budget
        return Insight(
            kind = Insight.Kind.DIGEST,
            title = "Budget forecast",
            body = "At the current pace you are projected to spend ${money(forecast.projectedTotal)} " +
                "by $periodFinish, over your ${money(budget)} budget by ${money(over)}.",
        )
    }

    fun buildAll(
        transactions: List<Transaction>,
        budget: BigDecimal?,
        periodStart: LocalDate?,
        today: LocalDate = LocalDate.now(),
        periodFinish: LocalDate? = null,
    ): List<Insight> =
        anomalies(transactions, today) + priceRises(transactions) +
            listOfNotNull(
                forecastAlert(transactions, budget, periodStart, periodFinish, today),
                weeklyDigest(transactions, budget, periodStart, today, periodFinish),
            )

    private fun money(value: BigDecimal): String =
        value.setScale(2, RoundingMode.HALF_UP).toPlainString()
}
