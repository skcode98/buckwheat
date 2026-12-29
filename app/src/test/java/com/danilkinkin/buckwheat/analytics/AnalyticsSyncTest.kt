package com.danilkinkin.buckwheat.analytics

import com.danilkinkin.buckwheat.analytics.insights.subscriptionPriceChanges
import com.danilkinkin.buckwheat.analytics.insights.upcomingBills
import com.danilkinkin.buckwheat.data.budget.BudgetScope
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.RecurringTemplateState
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.recurring.RecurringCadence
import com.danilkinkin.buckwheat.util.toDate
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class AnalyticsSyncTest {
    private val today = LocalDate.of(2026, 12, 29)
    private val rent = RecurringTemplate(125.toBigDecimal(), "Rent", 29)
    private val legacy = Transaction(TransactionType.SPENT, 50.toBigDecimal(), today.toDate(), "Rent")

    @Test fun previousTotalsMustUseTheSameCurrencyAndAccountScope() {
        val end = today.minusMonths(1).toDate()
        val period = BudgetPeriod(300.toBigDecimal(), today.minusMonths(2).toDate(), end, null,
            "INR", 125.toBigDecimal(), accountIds = "2,1")
        val candidates = listOf(period, period.copy(currencyCode = "USD"), period.copy(accountIds = ""),
            period.copy(paused = true), period.copy(isImported = true))
        assertEquals(listOf(period), comparablePeriods(candidates, BudgetScope(accountIds = "1,2"), "INR"))
    }

    @Test fun trendAverageExcludesFutureDaysButCountsElapsedZeroDays() {
        val totals = listOf(26497.toBigDecimal()) + List(30) { 0.toBigDecimal() }
        assertEquals("913.69", elapsedAverage(totals, 29).toPlainString())
        assertEquals("854.74", elapsedAverage(totals, 31).toPlainString())
    }

    @Test fun calendarAndInsightsKeepDailyLimitButRespectSelectedAccounts() {
        val limit = legacy.copy(type = TransactionType.SET_DAILY_BUDGET)
        val selected = legacy.copy(accountId = 2L)
        val rows = listOf(limit, legacy, selected, legacy.copy(type = TransactionType.INCOME))
        assertEquals(listOf(limit, selected), analyticsRows(rows, setOf(2L), 1L))
        assertEquals(rows, analyticsRows(rows, emptySet(), 1L))
        assertEquals(rows - selected, analyticsRows(rows, setOf(1L), 1L))
    }

    @Test fun weeklyOccurrencesMatchSafeTodayAcrossNewYear() {
        val weekly = rent.copy(cadence = RecurringCadence.Weekly.storageKey, anchorDate = today.toDate())
        val bills = upcomingBills(listOf(weekly), today)
        assertEquals(listOf(today, today.plusDays(7)), bills.map { it.dueDate })
        assertEquals(SafeToSpend.upcomingRecurringTotal(listOf(weekly), today), bills.sumOf { it.amount })
    }

    @Test fun hiddenAndDeferredBillsAreNotDue() {
        val hidden = rent.copy(state = RecurringTemplateState.HIDDEN)
        val later = rent.copy(nextPaymentDate = today.plusMonths(1).toDate())
        assertEquals(0, upcomingBills(listOf(hidden, later), today).size)
        assertEquals(0, subscriptionPriceChanges(listOf(legacy), listOf(hidden)).size)
    }
}
