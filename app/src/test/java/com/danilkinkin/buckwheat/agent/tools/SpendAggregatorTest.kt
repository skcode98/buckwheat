package com.danilkinkin.buckwheat.agent.tools

import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class SpendAggregatorTest {

    private fun tx(
        day: LocalDate,
        amount: String,
        comment: String = "",
        category: String? = null,
        type: TransactionType = TransactionType.SPENT,
    ): Transaction = Transaction(
        type = type,
        value = BigDecimal(amount),
        date = day.toDate(),
        comment = comment,
        category = category,
    )

    private val day1 = LocalDate.of(2026, 8, 1)
    private val day2 = LocalDate.of(2026, 8, 2)
    private val day3 = LocalDate.of(2026, 8, 3)

    @Test
    fun dailySeriesIncludesZeroDays() {
        val txs = listOf(tx(day1, "10"), tx(day3, "30"))
        val series = SpendAggregator.dailySeries(txs, day1, day3)

        assertEquals(3, series.size)
        assertEquals(0, BigDecimal("10").compareTo(series[0].total))
        assertEquals(0, BigDecimal.ZERO.compareTo(series[1].total))
        assertEquals(0, BigDecimal("30").compareTo(series[2].total))
    }

    @Test
    fun dailySeriesIgnoresIncome() {
        val txs = listOf(
            tx(day1, "10"),
            tx(day1, "500", type = TransactionType.INCOME),
        )
        val series = SpendAggregator.dailySeries(txs, day1, day1)

        assertEquals(0, BigDecimal("10").compareTo(series.single().total))
    }

    @Test
    fun categoryBreakdownSumsAndSortsDescending() {
        val txs = listOf(
            tx(day1, "40", category = "FOOD"),
            tx(day1, "10", category = "FOOD"),
            tx(day2, "80", category = "TRANSPORT"),
        )
        val breakdown = SpendAggregator.categoryBreakdown(txs)

        assertEquals(2, breakdown.size)
        assertEquals("TRANSPORT", breakdown[0].label)
        assertEquals(0, BigDecimal("80").compareTo(breakdown[0].total))
        assertEquals("FOOD", breakdown[1].label)
        assertEquals(2, breakdown[1].count)
        assertEquals(0, BigDecimal("50").compareTo(breakdown[1].total))
    }

    @Test
    fun topMerchantsGroupsByCommentAndRespectsLimit() {
        val txs = listOf(
            tx(day1, "10", comment = "Cafe"),
            tx(day2, "15", comment = "Cafe"),
            tx(day2, "100", comment = "Market"),
        )
        val merchants = SpendAggregator.topMerchants(txs, limit = 1)

        assertEquals(1, merchants.size)
        assertEquals("Market", merchants.single().name)
    }

    @Test
    fun searchMatchesCommentCaseInsensitivelyNewestFirst() {
        val txs = listOf(
            tx(day1, "10", comment = "Coffee shop"),
            tx(day2, "12", comment = "COFFEE beans"),
            tx(day3, "9", comment = "Bakery"),
        )
        val found = SpendAggregator.search(txs, query = "coffee", category = null, limit = 10)

        assertEquals(2, found.size)
        assertEquals("COFFEE beans", found[0].comment)
    }

    @Test
    fun searchMatchesPersistedCategory() {
        val txs = listOf(
            tx(day1, "10", comment = "random", category = "TRANSPORT"),
            tx(day2, "20", comment = "other", category = "FOOD"),
        )
        val found = SpendAggregator.search(txs, query = null, category = SpendCategory.TRANSPORT, limit = 10)

        assertEquals(1, found.size)
        assertEquals("random", found.single().comment)
    }

    @Test
    fun yearReviewIgnoresBudgetMarkerIncome() {
        val txs = listOf(
            tx(day1, "10"),
            tx(day1, "500", type = TransactionType.INCOME),
            tx(day1, "1000", type = TransactionType.INCOME).copy(isBudgetMarker = true),
        )
        val review = SpendAggregator.yearReview(txs, 2026)

        assertEquals(0, BigDecimal("500").compareTo(review.totalIncome))
        assertEquals(2, review.transactionCount)
    }
}
