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
        val txs = listOf(
            tx(LocalDate.of(2026, 7, 15), "1000"),
            tx(today.minusDays(1), "201", "big purchase"),
        )
        val anomalies = InsightsEngine.anomalies(txs, today)
        assertEquals(1, anomalies.size)
        assertEquals(Insight.Kind.ANOMALY, anomalies[0].kind)
        assertTrue(anomalies[0].body.contains("big purchase"))
    }

    @Test
    fun spendExactlyTwiceDailyAverageIsNotFlagged() {
        // Other total 1400 + candidate 100 = 1500; daily avg 50; threshold 100 == candidate.
        val txs = listOf(
            tx(LocalDate.of(2026, 7, 15), "1400"),
            tx(today.minusDays(1), "100"),
        )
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
}
