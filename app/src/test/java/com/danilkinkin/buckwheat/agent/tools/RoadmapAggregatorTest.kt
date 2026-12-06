package com.danilkinkin.buckwheat.agent.tools

import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

class RoadmapAggregatorTest {

    private fun tx(
        day: LocalDate,
        amount: String,
        comment: String = "",
        type: TransactionType = TransactionType.SPENT,
        category: String? = null,
    ): Transaction = Transaction(
        type = type,
        value = BigDecimal(amount),
        date = Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant()),
        comment = comment,
        category = category,
    )

    private val today: LocalDate = LocalDate.of(2026, 8, 10)

    @Test
    fun whatIfComputesSavingFromCategoryCut() {
        val txs = listOf(
            tx(today.minusDays(1), "1000", "groceries", category = "FOOD"),
            tx(today.minusDays(2), "500", "taxi", category = "TRANSPORT"),
            tx(today.minusDays(60), "9999", "old groceries", category = "FOOD"),
        )
        val result = SpendAggregator.whatIf(txs, SpendCategory.FOOD, 10.0, today)
        assertEquals("FOOD", result.categoryLabel)
        assertEquals(0, BigDecimal("1000.00").compareTo(result.windowSpend))
        assertEquals(0, BigDecimal("100.00").compareTo(result.savingFromCut))
    }

    @Test
    fun nextPaydayRollsForwardAfterToday() {
        assertEquals(
            LocalDate.of(2026, 9, 5),
            SpendAggregator.nextPayday(LocalDate.of(2026, 7, 5), today),
        )
        assertEquals(
            LocalDate.of(2026, 9, 10),
            SpendAggregator.nextPayday(LocalDate.of(2026, 8, 10), today),
        )
        assertNull(SpendAggregator.nextPayday(null, today))
    }

    @Test
    fun yearReviewAggregatesYear() {
        val txs = listOf(
            tx(LocalDate.of(2026, 1, 10), "100", "groceries", category = "FOOD"),
            tx(LocalDate.of(2026, 1, 10), "50", "cafe", category = "FOOD"),
            tx(LocalDate.of(2026, 3, 5), "200", "salary", type = TransactionType.INCOME),
            tx(LocalDate.of(2025, 12, 31), "777", "last year", category = "FOOD"),
        )
        val review = SpendAggregator.yearReview(txs, 2026)
        assertEquals(0, BigDecimal("150").compareTo(review.totalSpent))
        assertEquals(0, BigDecimal("200").compareTo(review.totalIncome))
        assertEquals(12, review.monthlyTotals.size)
        assertEquals(0, BigDecimal("150").compareTo(review.monthlyTotals[0]))
        assertEquals(0, BigDecimal.ZERO.setScale(2).compareTo(review.monthlyTotals[1].setScale(2)))
        assertEquals(3, review.transactionCount)
    }
}
