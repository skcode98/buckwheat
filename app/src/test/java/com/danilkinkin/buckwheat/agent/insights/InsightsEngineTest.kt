package com.danilkinkin.buckwheat.agent.insights

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

class InsightsEngineTest {

    private fun tx(
        day: LocalDate,
        amount: String,
        comment: String = "spend",
        type: TransactionType = TransactionType.SPENT,
    ): Transaction = Transaction(
        type = type,
        value = BigDecimal(amount),
        date = Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant()),
        comment = comment,
    )

    private val today: LocalDate = LocalDate.of(2026, 8, 10)

    @Test
    fun anomalyAboveTwiceDailyAverageIsFlagged() {
        // 10 active days of 50 plus a 201 purchase yesterday: active-day average is
        // 701/11 ≈ 63.7, threshold ≈127, so 201 is flagged.
        val txs = (0 until 10).map { i ->
            tx(today.minusDays(20 - i.toLong()), "50")
        } + tx(today.minusDays(1), "201", "big purchase")
        val anomalies = InsightsEngine.anomalies(txs, today)
        assertEquals(1, anomalies.size)
        assertEquals(Insight.Kind.ANOMALY, anomalies[0].kind)
        assertTrue(anomalies[0].body.contains("big purchase"))
    }

    @Test
    fun spendExactlyTwiceDailyAverageIsNotFlagged() {
        // 4 active days totalling 400 (100+50+50+200): average 100, threshold 200.
        // The 200 candidate equals (not exceeds) twice the average, so it is not flagged.
        val txs = listOf(
            tx(today.minusDays(9), "100"),
            tx(today.minusDays(8), "50"),
            tx(today.minusDays(7), "50"),
            tx(today.minusDays(1), "200"),
        )
        assertTrue(InsightsEngine.anomalies(txs, today).isEmpty())
    }

    @Test
    fun singleSpendIsNotAnomalousAgainstItself() {
        // One spend in the window: active-day average equals the spend itself, so it
        // can never exceed twice the average.
        val txs = listOf(tx(today.minusDays(1), "250"))
        assertTrue(InsightsEngine.anomalies(txs, today).isEmpty())
    }

    @Test
    fun incomeIsIgnoredForAnomalies() {
        val txs = listOf(
            tx(today.minusDays(1), "50000", "salary", TransactionType.INCOME),
        )
        assertTrue(InsightsEngine.anomalies(txs, today).isEmpty())
    }

    @Test
    fun priceRiseAboveTenPercentIsFlagged() {
        val txs = listOf(
            tx(LocalDate.of(2026, 6, 1), "100", "Gym"),
            tx(LocalDate.of(2026, 7, 1), "100", "Gym"),
            tx(LocalDate.of(2026, 8, 1), "120", "Gym"),
        )
        val rises = InsightsEngine.priceRises(txs)
        assertEquals(1, rises.size)
        assertEquals(Insight.Kind.PRICE_RISE, rises[0].kind)
        assertTrue(rises[0].body.contains("20%"))
    }

    @Test
    fun smallPriceRiseIsNotFlagged() {
        val txs = listOf(
            tx(LocalDate.of(2026, 6, 1), "100", "Gym"),
            tx(LocalDate.of(2026, 7, 1), "100", "Gym"),
            tx(LocalDate.of(2026, 8, 1), "105", "Gym"),
        )
        assertTrue(InsightsEngine.priceRises(txs).isEmpty())
    }

    @Test
    fun weeklyDigestReportsWeekSpend() {
        val monday = today.minusDays(today.dayOfWeek.value - 1L)
        val txs = listOf(tx(monday, "500", "groceries"))
        val digest = InsightsEngine.weeklyDigest(txs, BigDecimal("3000"), today.minusDays(9), today)
        assertNotNull(digest)
        assertEquals(Insight.Kind.DIGEST, digest!!.kind)
        assertTrue(digest.body.contains("500.00"))
    }

    @Test
    fun weeklyDigestNullWithoutSpends() {
        val digest = InsightsEngine.weeklyDigest(emptyList(), BigDecimal("3000"), today.minusDays(9), today)
        assertNull(digest)
    }

    @Test
    fun forecastAlertWhenPaceOvershootsBudget() {
        // 30-day period, 16 days elapsed at 1000/day = 16000 spent; projection 30000
        // against a 20000 budget must warn.
        val start = LocalDate.of(2026, 8, 1)
        val finish = LocalDate.of(2026, 8, 30)
        val txs = (1..15).map { tx(LocalDate.of(2026, 8, it), "1000") }

        val alert = InsightsEngine.forecastAlert(
            txs, BigDecimal("20000"), start, finish, LocalDate.of(2026, 8, 16),
        )

        assertNotNull(alert)
        assertEquals("Budget forecast", alert!!.title)
        assertTrue(alert.body.contains("over your 20000.00 budget"))
    }

    @Test
    fun forecastAlertSkippedEarlyInPeriod() {
        val start = LocalDate.of(2026, 8, 1)
        val finish = LocalDate.of(2026, 8, 30)
        val txs = (1..4).map { tx(LocalDate.of(2026, 8, it), "1000") }

        val alert = InsightsEngine.forecastAlert(
            txs, BigDecimal("20000"), start, finish, LocalDate.of(2026, 8, 5),
        )

        assertNull(alert)
    }

    @Test
    fun forecastAlertSilentWithinBudget() {
        val start = LocalDate.of(2026, 8, 1)
        val finish = LocalDate.of(2026, 8, 30)
        val txs = (1..15).map { tx(LocalDate.of(2026, 8, it), "1000") }

        val alert = InsightsEngine.forecastAlert(txs, BigDecimal("40000"), start, finish, today)

        assertNull(alert)
    }
}
