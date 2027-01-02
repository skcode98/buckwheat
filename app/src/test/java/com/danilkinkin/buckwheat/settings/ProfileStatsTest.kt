package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

class ProfileStatsTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 27)

    private fun tx(
        day: LocalDate,
        amount: String,
        comment: String = "test",
        category: String? = null,
        type: TransactionType = TransactionType.SPENT,
        isBudgetMarker: Boolean = false,
    ) = Transaction(
        type = type,
        value = BigDecimal(amount),
        date = day.toDate(),
        comment = comment,
        category = category,
        isBudgetMarker = isBudgetMarker,
    )

    @Test
    fun emptyInputGivesEmptyStats() {
        val stats = buildProfileStats(emptyList(), today)
        assertNull(stats.memberSince)
        assertEquals(0L, stats.daysManaged)
        assertEquals(BigDecimal.ZERO, stats.totalSpend)
        assertTrue(stats.topItems.isEmpty())
        assertNull(stats.topCategory)
        assertNull(stats.biggestSpend)
        assertTrue(stats.topMonths.isEmpty())
    }

    @Test
    fun singleSpendTodayCountsOneDay() {
        val stats = buildProfileStats(listOf(tx(today, "100")), today)
        assertEquals(today, stats.memberSince)
        assertEquals(1L, stats.daysManaged)
        assertEquals(0, BigDecimal("100").compareTo(stats.totalSpend))
    }

    @Test
    fun memberSinceIsEarliestAndDaysInclusive() {
        val stats = buildProfileStats(
            listOf(
                tx(today.minusDays(9), "10"),
                tx(today.minusDays(29), "20"),
                tx(today, "30"),
            ),
            today,
        )
        assertEquals(today.minusDays(29), stats.memberSince)
        assertEquals(30L, stats.daysManaged)
    }

    @Test
    fun nonSpendZeroAndNegativeExcluded() {
        val stats = buildProfileStats(
            listOf(
                tx(today, "5000", type = TransactionType.INCOME),
                tx(today, "0"),
                tx(today, "-50"),
                tx(today, "120"),
            ),
            today,
        )
        assertEquals(0, BigDecimal("120").compareTo(stats.totalSpend))
        assertEquals(1L, stats.daysManaged)
    }

    @Test
    fun budgetMarkersExcludedFromTotalMonthsAndHighlights() {
        val stats = buildProfileStats(
            listOf(
                tx(today, "100000", "budget", isBudgetMarker = true),
                tx(LocalDate.of(2026, 11, 5), "120", "tea"),
                tx(today, "80", "groceries"),
            ),
            today,
        )
        assertEquals(0, BigDecimal("200").compareTo(stats.totalSpend))
        assertEquals(2, stats.topMonths.size)
        assertEquals(YearMonth.of(2026, 11), stats.topMonths[0].first)
        assertEquals(0, BigDecimal("120").compareTo(stats.topMonths[0].second))
        assertEquals(YearMonth.of(2026, 12), stats.topMonths[1].first)
        assertEquals(0, BigDecimal("80").compareTo(stats.topMonths[1].second))
        assertEquals(0, BigDecimal("120").compareTo(stats.biggestSpend!!.amount))
        assertEquals(LocalDate.of(2026, 11, 5), stats.memberSince)
    }

    @Test
    fun topItemsGroupCaseInsensitiveAndTakeTop3() {
        val stats = buildProfileStats(
            listOf(
                tx(today, "50", "Tea"),
                tx(today, "30", "tea "),
                tx(today, "200", "Groceries"),
                tx(today, "90", "Bus"),
                tx(today, "10", "Bus"),
                tx(today, "5", "Coffee"),
            ),
            today,
        )
        assertEquals(3, stats.topItems.size)
        assertEquals("Groceries", stats.topItems[0].label)
        assertEquals("Bus", stats.topItems[1].label)
        assertEquals(0, BigDecimal("100").compareTo(stats.topItems[1].total))
        assertEquals(2, stats.topItems[1].count)
        assertEquals("Tea", stats.topItems[2].label)
        assertEquals(0, BigDecimal("80").compareTo(stats.topItems[2].total))
        assertEquals(2, stats.topItems[2].count)
    }

    @Test
    fun topCategoryPrefersStoredCategory() {
        val stats = buildProfileStats(
            listOf(
                tx(today, "300", "random note", category = "TRAVEL"),
                tx(today, "100", "lunch with team"),
            ),
            today,
        )
        assertEquals(CategoryKey.BuiltIn(SpendCategory.TRAVEL), stats.topCategory?.first)
        assertEquals(0, BigDecimal("300").compareTo(stats.topCategory!!.second))
    }

    @Test
    fun biggestSpendUsesMaxAndFallsBackToCategoryLabel() {
        val stats = buildProfileStats(
            listOf(
                tx(today.minusDays(3), "999", " ", category = "BILLS"),
                tx(today, "10", "tea"),
            ),
            today,
        )
        assertEquals(0, BigDecimal("999").compareTo(stats.biggestSpend!!.amount))
        assertEquals("BILLS", stats.biggestSpend!!.label)
        assertEquals(today.minusDays(3), stats.biggestSpend!!.date)
    }

    @Test
    fun topMonthsAggregateAndOrderDesc() {
        val stats = buildProfileStats(
            listOf(
                tx(LocalDate.of(2026, 11, 5), "100"),
                tx(LocalDate.of(2026, 11, 20), "50"),
                tx(LocalDate.of(2026, 12, 1), "400"),
                tx(LocalDate.of(2026, 10, 1), "200"),
                tx(LocalDate.of(2025, 1, 1), "10"),
            ),
            today,
        )
        assertEquals(3, stats.topMonths.size)
        assertEquals(YearMonth.of(2026, 12), stats.topMonths[0].first)
        assertEquals(YearMonth.of(2026, 10), stats.topMonths[1].first)
        assertEquals(YearMonth.of(2026, 11), stats.topMonths[2].first)
        assertEquals(0, BigDecimal("150").compareTo(stats.topMonths[2].second))
    }
}
