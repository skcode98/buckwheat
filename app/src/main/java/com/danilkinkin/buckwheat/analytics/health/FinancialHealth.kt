package com.danilkinkin.buckwheat.analytics.health

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** The five independent pillars of the financial health score. */
enum class HealthPillar(val weight: Int) {
    RUNWAY(30),
    SAVINGS_RATE(30),
    DEBT_TO_ASSET(15),
    CASH_FLOW_CONSISTENCY(15),
    INVESTMENT_RATIO(10),
}

enum class HealthBand {
    INSUFFICIENT_DATA,
    VERY_BAD,
    BAD,
    NORMAL,
    GOOD,
    VERY_GOOD,
}

enum class HealthPillarExplain(val unlockHint: Boolean = false) {
    RUNWAY_FORMULA,
    SAVINGS_FORMULA,
    DEBT_FORMULA,
    CASH_FLOW_FORMULA,
    INVESTMENT_FORMULA,
    RUNWAY_UNLOCK,
    SAVINGS_UNLOCK,
    DEBT_UNLOCK,
    CASH_FLOW_UNLOCK,
    INVESTMENT_UNLOCK,
}

data class HealthPillarResult(
    val pillar: HealthPillar,
    val rawValue: Double?,
    val score: Double?,
    val formula: HealthPillarExplain,
    val unlock: HealthPillarExplain,
) {
    val weight: Int get() = pillar.weight
    val isPaused: Boolean get() = score == null
    val weightedValue: Double get() = if (score == null) 0.0 else weight * score / 100.0
}

data class HealthResult(
    val pillars: List<HealthPillarResult>,
    val score: Double?,
    val band: HealthBand,
    val measurableWeight: Int,
    val pausedWeight: Int,
    val earnedPoints: Double,
    val pendingPoints: Double,
    val lowReliability: Boolean,
) {
    companion object {
        const val MIN_MEASURABLE_WEIGHT = 42
        const val LOW_RELIABILITY_PERCENT = 0.55
        const val TOTAL_WEIGHT = 100
    }
}

/** Raw metrics for the five pillars. Null means the metric cannot be measured. */
data class HealthMetrics(
    val runwayMonths: Double?,
    val savingsRatePercent: Double?,
    val debtToAssetRatio: Double?,
    val cashFlowConsistencyPercent: Double?,
    val investmentRatioPercent: Double?,
)

/**
 * Pure reimplementation of the five-pillar scoring model. It has no Android or
 * database dependencies so it can be tested and reused from analytics/UI.
 */
object FinancialHealthCalculator {
    private const val SAVINGS_CURVE_CEILING = 98.0
    private const val INVESTMENT_FULL_RATIO = 25.0
    private const val EMERGENCY_FUND_MONTHS = 5.0

    fun calculate(metrics: HealthMetrics): HealthResult {
        val runwayScore = metrics.runwayMonths?.let(::runwayScore)
        val savingsScore = metrics.savingsRatePercent?.let(::savingsScore)
        val debtScore = metrics.debtToAssetRatio?.let(::debtScore)
        val cashFlowScore = metrics.cashFlowConsistencyPercent?.let(::clampPercent)
        val investmentScore = investmentScore(metrics.investmentRatioPercent, metrics.runwayMonths)

        val pillars = listOf(
            pillar(HealthPillar.RUNWAY, metrics.runwayMonths, runwayScore),
            pillar(HealthPillar.SAVINGS_RATE, metrics.savingsRatePercent, savingsScore),
            pillar(HealthPillar.DEBT_TO_ASSET, metrics.debtToAssetRatio, debtScore),
            pillar(HealthPillar.CASH_FLOW_CONSISTENCY, metrics.cashFlowConsistencyPercent, cashFlowScore),
            pillar(HealthPillar.INVESTMENT_RATIO, metrics.investmentRatioPercent, investmentScore),
        )

        val measurableWeight = pillars.filterNot { it.isPaused }.sumOf { it.weight }
        val earnedPoints = pillars.sumOf { it.weightedValue }
        val score = if (measurableWeight < HealthResult.MIN_MEASURABLE_WEIGHT) {
            null
        } else {
            clampPercent(earnedPoints / measurableWeight * 100.0)
        }
        val pausedWeight = HealthResult.TOTAL_WEIGHT - measurableWeight
        val pendingPoints = measurableWeight - earnedPoints
        return HealthResult(
            pillars = pillars,
            score = score,
            band = bandFor(score),
            measurableWeight = measurableWeight,
            pausedWeight = pausedWeight,
            earnedPoints = earnedPoints,
            pendingPoints = pendingPoints,
            lowReliability = measurableWeight < HealthResult.TOTAL_WEIGHT * HealthResult.LOW_RELIABILITY_PERCENT,
        )
    }

    fun runwayScore(months: Double): Double {
        val safe = max(0.0, months)
        return clampPercent(100.0 * (1.0 - exp(-safe / 6.0)))
    }

    /** Shared logistic curve used by savings and investment ratios. */
    fun ratioCurve(x: Double): Double = if (x <= 10.109) {
        100.0 / (1.0 + exp(-5.0 - 0.95 * (x - 15.0))) - 2.0
    } else {
        100.0 / (1.0 + exp(-1.25 - 0.2 * (x - 15.0))) - 2.0
    }

    fun savingsScore(percent: Double): Double {
        val safe = max(0.0, percent)
        return clampPercent(ratioCurve(safe) / SAVINGS_CURVE_CEILING * 100.0)
    }

    fun debtScore(ratio: Double): Double = clampPercent(100.0 * exp(-1.5 * max(0.0, ratio)))

    fun investmentScore(ratioPercent: Double?, runwayMonths: Double?): Double? {
        if (ratioPercent == null || runwayMonths == null) return null
        val ratio = max(0.0, ratioPercent)
        val baseDenominator = ratioCurve(INVESTMENT_FULL_RATIO) - ratioCurve(0.0)
        if (baseDenominator <= 0.0) return 0.0
        val baseScore = (ratioCurve(ratio) - ratioCurve(0.0)) / baseDenominator * 100.0
        val emergencyFactor = (runwayMonths / EMERGENCY_FUND_MONTHS).coerceIn(0.0, 1.0)
        return clampPercent(baseScore) * emergencyFactor
    }

    fun bandFor(score: Double?): HealthBand = when {
        score == null -> HealthBand.INSUFFICIENT_DATA
        score < 20.0 -> HealthBand.VERY_BAD
        score < 40.0 -> HealthBand.BAD
        score < 60.0 -> HealthBand.NORMAL
        score < 80.0 -> HealthBand.GOOD
        else -> HealthBand.VERY_GOOD
    }

    private fun clampPercent(value: Double): Double = value.coerceIn(0.0, 100.0)

    private fun pillar(pillar: HealthPillar, raw: Double?, score: Double?): HealthPillarResult {
        val (formula, unlock) = when (pillar) {
            HealthPillar.RUNWAY -> HealthPillarExplain.RUNWAY_FORMULA to HealthPillarExplain.RUNWAY_UNLOCK
            HealthPillar.SAVINGS_RATE -> HealthPillarExplain.SAVINGS_FORMULA to HealthPillarExplain.SAVINGS_UNLOCK
            HealthPillar.DEBT_TO_ASSET -> HealthPillarExplain.DEBT_FORMULA to HealthPillarExplain.DEBT_UNLOCK
            HealthPillar.CASH_FLOW_CONSISTENCY -> HealthPillarExplain.CASH_FLOW_FORMULA to HealthPillarExplain.CASH_FLOW_UNLOCK
            HealthPillar.INVESTMENT_RATIO -> HealthPillarExplain.INVESTMENT_FORMULA to HealthPillarExplain.INVESTMENT_UNLOCK
        }
        return HealthPillarResult(
            pillar = pillar,
            rawValue = raw,
            score = score?.let(::clampPercent),
            formula = formula,
            unlock = unlock,
        )
    }
}

/** Inputs for the metric definitions. Monetary amounts are positive magnitudes. */
data class CashFlowPeriod(
    val start: LocalDate,
    val end: LocalDate,
    val income: Double,
    val expense: Double,
)

object HealthMetricCalculator {
    fun runwayMonths(
        accountMoney: Double,
        expense: Double,
        elapsedDays: Long,
        countedTransactionCount: Int,
    ): Double? {
        if (countedTransactionCount < 4 || expense == 0.0 || elapsedDays <= 0) return null
        val monthlyExpense = expense / elapsedDays.toDouble() * 30.0
        if (monthlyExpense <= 0.0) return null
        return max(accountMoney / monthlyExpense, 0.0)
    }

    fun savingsRatePercent(
        income: Double,
        expense: Double,
        countedTransactionCount: Int,
    ): Double? = when {
        income <= 0.0 -> if (countedTransactionCount >= 10) 0.0 else null
        else -> max((income - expense) / income * 100.0, 0.0)
    }

    fun debtToAssetRatio(
        grossAssets: Double?,
        debts: Double?,
    ): Double? {
        if (grossAssets == null && debts == null) return null
        val assets = grossAssets ?: 0.0
        val debt = debts ?: 0.0
        if (assets <= 0.0 && debt <= 0.0) return null
        if (assets <= 0.0) return Double.POSITIVE_INFINITY
        return max(debt, 0.0) / assets
    }

    /**
     * Percent of active periods whose spending stayed within their share of income.
     * Future and very short (<3 elapsed days) periods are excluded.
     */
    fun cashFlowConsistencyPercent(periods: List<CashFlowPeriod>, now: LocalDate): Double? {
        val active = periods.mapNotNull { period ->
            if (period.start.isAfter(now)) return@mapNotNull null
            val elapsedEnd = if (period.end.isBefore(now)) period.end else now
            if (elapsedEnd.isBefore(period.start)) return@mapNotNull null
            val elapsedDays = ChronoUnit.DAYS.between(period.start, elapsedEnd) + 1
            if (elapsedDays < 3) return@mapNotNull null
            if (period.income == 0.0 && period.expense == 0.0) return@mapNotNull null
            ActivePeriod(elapsedDays.toDouble(), period.income, max(period.expense, 0.0))
        }
        if (active.size < 3) return null
        val totalIncome = active.sumOf { it.income }
        if (totalIncome <= 0.0) return null
        val totalDays = active.sumOf { it.elapsedDays }
        if (totalDays <= 0.0) return null
        var earned = 0.0
        active.forEach { period ->
            val share = totalIncome * period.elapsedDays / totalDays
            if (share > 0.0) {
                earned += (2.0 - period.expense / share).coerceIn(0.0, 1.0)
            }
        }
        return earned / active.size * 100.0
    }

    fun investmentRatioPercent(
        investedAmount: Double,
        income: Double,
        hasInvestmentAccountInRange: Boolean,
    ): Double? {
        if (!hasInvestmentAccountInRange) return null
        if (income <= 0.0) return if (investedAmount > 0.0) 100.0 else 0.0
        return max(investedAmount, 0.0) / income * 100.0
    }

    private data class ActivePeriod(val elapsedDays: Double, val income: Double, val expense: Double)
}
