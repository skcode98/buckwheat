package com.danilkinkin.buckwheat.home

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class SpendingHomeTest {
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
