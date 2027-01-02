package com.danilkinkin.buckwheat.analytics.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FinancialHealthTest {
    private val allMetrics = HealthMetrics(
        runwayMonths = 6.0,
        savingsRatePercent = 20.0,
        debtToAssetRatio = 0.0,
        cashFlowConsistencyPercent = 100.0,
        investmentRatioPercent = 25.0,
    )

    @Test
    fun `runway curve is zero at zero and bounded`() {
        assertEquals(0.0, FinancialHealthCalculator.runwayScore(0.0), 1e-9)
        assertEquals(100.0 * (1 - kotlin.math.exp(-1.0)), FinancialHealthCalculator.runwayScore(6.0), 1e-9)
        assertEquals(100.0, FinancialHealthCalculator.runwayScore(1_000.0), 1e-9)
    }

    @Test
    fun `savings curve has both branches and never exceeds 100`() {
        val low = FinancialHealthCalculator.savingsScore(0.0)
        val high = FinancialHealthCalculator.savingsScore(10.0)
        val atBreak = FinancialHealthCalculator.savingsScore(10.109)
        val above = FinancialHealthCalculator.savingsScore(10.110)
        assertTrue(low in 0.0..100.0)
        assertTrue(high < atBreak)
        assertTrue(atBreak in 0.0..100.0)
        assertTrue(above in 0.0..100.0)
        assertEquals(100.0, FinancialHealthCalculator.savingsScore(80.0), 1e-3)
    }

    @Test
    fun `debt score decays with ratio and clamps`() {
        assertEquals(100.0, FinancialHealthCalculator.debtScore(0.0), 1e-9)
        assertEquals(100.0 * kotlin.math.exp(-1.5), FinancialHealthCalculator.debtScore(1.0), 1e-9)
        assertTrue(FinancialHealthCalculator.debtScore(100.0) < 1.0)
    }

    @Test
    fun `investment score scales with emergency fund progress and ratio cap`() {
        val full = FinancialHealthCalculator.investmentScore(25.0, 6.0)!!
        assertEquals(100.0, full, 1e-6)
        val halfEmergency = FinancialHealthCalculator.investmentScore(25.0, 2.5)!!
        assertEquals(50.0, halfEmergency, 1e-6)
        assertNull(FinancialHealthCalculator.investmentScore(null, 6.0))
        assertNull(FinancialHealthCalculator.investmentScore(10.0, null))
        assertEquals(full, FinancialHealthCalculator.investmentScore(40.0, 6.0)!!, 1e-6)
    }

    @Test
    fun `weights determine measurable threshold reliability and score`() {
        val onlyRunway = FinancialHealthCalculator.calculate(
            HealthMetrics(null, null, null, null, null).copy(runwayMonths = 6.0),
        )
        assertNull(onlyRunway.score)
        assertEquals(30, onlyRunway.measurableWeight)
        assertEquals(HealthBand.INSUFFICIENT_DATA, onlyRunway.band)
        assertTrue(onlyRunway.lowReliability)

        val runwayAndDebt = FinancialHealthCalculator.calculate(
            HealthMetrics(6.0, null, 0.0, null, null),
        )
        assertEquals(45, runwayAndDebt.measurableWeight)
        assertTrue(runwayAndDebt.lowReliability)
        assertNotNull(runwayAndDebt.score)

        val meaningful = FinancialHealthCalculator.calculate(
            HealthMetrics(6.0, 20.0, 0.0, 100.0, null),
        )
        assertEquals(90, meaningful.measurableWeight)
        assertFalse(meaningful.lowReliability)
        assertEquals(10, meaningful.pausedWeight)
    }

    @Test
    fun `band thresholds match review bands`() {
        assertEquals(HealthBand.VERY_BAD, FinancialHealthCalculator.bandFor(19.99))
        assertEquals(HealthBand.BAD, FinancialHealthCalculator.bandFor(20.0))
        assertEquals(HealthBand.NORMAL, FinancialHealthCalculator.bandFor(40.0))
        assertEquals(HealthBand.GOOD, FinancialHealthCalculator.bandFor(60.0))
        assertEquals(HealthBand.VERY_GOOD, FinancialHealthCalculator.bandFor(80.0))
        assertEquals(HealthBand.INSUFFICIENT_DATA, FinancialHealthCalculator.bandFor(null))
    }

    @Test
    fun `full metrics produce weighted score`() {
        val result = FinancialHealthCalculator.calculate(allMetrics)
        assertNotNull(result.score)
        assertTrue(result.score!! in 0.0..100.0)
        assertEquals(100, result.measurableWeight)
        assertEquals(0, result.pausedWeight)
        assertEquals(5, result.pillars.size)
    }

    @Test
    fun `metric calculators handle low samples and zero income`() {
        assertNull(HealthMetricCalculator.runwayMonths(1000.0, 300.0, 30, 3))
        assertNull(HealthMetricCalculator.runwayMonths(1000.0, 0.0, 30, 10))
        assertEquals(1.0, HealthMetricCalculator.runwayMonths(300.0, 300.0, 30, 4)!!, 1e-9)
        assertNull(HealthMetricCalculator.savingsRatePercent(0.0, 10.0, 9))
        assertEquals(0.0, HealthMetricCalculator.savingsRatePercent(0.0, 10.0, 10)!!, 1e-9)
        assertEquals(20.0, HealthMetricCalculator.savingsRatePercent(100.0, 80.0, 2)!!, 1e-9)
        assertNull(HealthMetricCalculator.debtToAssetRatio(null, null))
        assertNull(HealthMetricCalculator.debtToAssetRatio(0.0, 0.0))
        assertTrue(HealthMetricCalculator.debtToAssetRatio(0.0, 10.0)!!.isInfinite())
        assertEquals(0.5, HealthMetricCalculator.debtToAssetRatio(200.0, 100.0)!!, 1e-9)
    }

    @Test
    fun `cash flow consistency excludes future and short periods`() {
        val now = LocalDate.of(2026, 6, 30)
        val periods = listOf(
            CashFlowPeriod(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), 100.0, 80.0),
            CashFlowPeriod(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28), 100.0, 100.0),
            CashFlowPeriod(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31), 100.0, 300.0),
            CashFlowPeriod(LocalDate.of(2026, 6, 29), LocalDate.of(2026, 6, 30), 999.0, 0.0),
            CashFlowPeriod(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31), 100.0, 0.0),
        )
        val result = HealthMetricCalculator.cashFlowConsistencyPercent(periods, now)!!
        // Shares are income-proportional over active elapsed days (31/28/31). Earned: 1 + 0.9286 + 0 = 1.9286 / 3.
        assertEquals(64.28571428571429, result, 1e-6)
        assertNull(
            HealthMetricCalculator.cashFlowConsistencyPercent(periods.take(2), now),
        )
        assertNull(
            HealthMetricCalculator.cashFlowConsistencyPercent(
                periods.take(3).map { it.copy(income = 0.0) },
                now,
            ),
        )
    }

    @Test
    fun `investment ratio pauses without account and handles zero income`() {
        assertNull(HealthMetricCalculator.investmentRatioPercent(10.0, 100.0, false))
        assertEquals(0.0, HealthMetricCalculator.investmentRatioPercent(0.0, 0.0, true)!!, 1e-9)
        assertEquals(100.0, HealthMetricCalculator.investmentRatioPercent(10.0, 0.0, true)!!, 1e-9)
        assertEquals(25.0, HealthMetricCalculator.investmentRatioPercent(25.0, 100.0, true)!!, 1e-9)
    }
}
