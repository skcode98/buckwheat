package com.danilkinkin.buckwheat.home

import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.categoryTotals
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class SpendingHomeTest {
    @Test fun formAcceptsPositiveDecimalAmountsOnly() {
        assertEquals(BigDecimal("12.50"), formAmount("12,50"))
        assertEquals(BigDecimal("0.25"), formAmount(".25"))
        listOf("", "0", "-1", "1e6", "1,00.00", "0.001", "1.").forEach {
            assertEquals(null, formAmount(it))
        }
    }

    @Test fun chartInputsKeepCustomCategoriesAndExcludeFutureAndDeletedRows() {
        val summary = spendingSummary(listOf(
            spend(0).copy(category = "Train pass"), spend(1).copy(category = "FOOD"),
            spend(2).copy(category = "FOOD"), spend(-1), spend(0).copy(isDeleted = true),
        ), today)
        assertEquals(3, summary.expenses.size)
        val totals = categoryTotals(summary.expenses).toMap()
        assertEquals(BigDecimal("1.23"), totals[CategoryKey.Custom("Train pass")])
        assertEquals(BigDecimal("2.46"), totals.values.maxOrNull())
    }

    private val today = LocalDate.of(2026, 1, 2)
    private fun spend(daysAgo: Long) =
        Transaction(TransactionType.SPENT, BigDecimal("1.23"), today.minusDays(daysAgo).toDate())

    @Test fun weekCrossesYearBoundaryAndKeepsEmptyDays() {
        val summary = spendingSummary(listOf(spend(6), spend(0), spend(7), spend(0)), today)
        assertEquals(7, summary.days.size)
        assertEquals(BigDecimal("1.23"), summary.days.first())
        assertEquals(BigDecimal.ZERO, summary.days[1])
        assertEquals(BigDecimal("2.46"), summary.days.last())
        assertEquals(BigDecimal("4.92"), summary.total)
        assertEquals(listOf(spend(0), spend(0), spend(6)), summary.recent)
    }

    @Test fun excludesNonSpendingDeletedAndFutureDays() {
        val summary = spendingSummary(listOf(
            spend(-1), spend(1).copy(isDeleted = true),
            spend(0).copy(type = TransactionType.INCOME),
            spend(0).copy(type = TransactionType.TRANSFER),
        ), today)
        assertTrue(summary.recent.isEmpty())
        assertTrue(summary.days.all { it.signum() == 0 })
        assertEquals(BigDecimal.ZERO, summary.total)
    }
}
