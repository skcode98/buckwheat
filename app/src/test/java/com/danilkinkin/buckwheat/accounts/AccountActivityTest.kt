package com.danilkinkin.buckwheat.accounts

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class AccountActivityTest {
    @Test
    fun spendingByMethodStopsAtNextMonthAndIgnoresTransfersAndIncome() {
        val month = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 1) }
        val next = Calendar.getInstance().apply { clear(); set(2027, Calendar.JANUARY, 1) }
        val rows = listOf(
            tx(TransactionType.SPENT, "10", date = month.time),
            tx(TransactionType.SPENT, "100", 2, date = month.time),
            tx(TransactionType.SPENT, "9900", 2, date = Date(next.timeInMillis - 1)),
            tx(TransactionType.SPENT, "700", 2, date = next.time),
            tx(TransactionType.INCOME, "300", 2, date = month.time),
            tx(TransactionType.TRANSFER, "500", 2, 1, month.time),
        )
        val current = AccountActivity.thisMonth(rows, month.time)
        assertEquals(5, current.size)
        val spending = AccountActivity.spendingByAccount(rows, 1, month.time)
        assertAmount("10", spending.getValue(1L))
        assertAmount("10000", spending.getValue(2L))
    }


    private fun tx(
        type: TransactionType,
        value: String,
        accountId: Long? = null,
        toAccountId: Long? = null,
        date: Date = Date(1_700_000_000_000L),
    ): Transaction = Transaction(
        type = type,
        value = BigDecimal(value),
        date = date,
        accountId = accountId,
        toAccountId = toAccountId,
    )

    private fun assertAmount(expected: String, actual: BigDecimal) {
        assertEquals(0, BigDecimal(expected).compareTo(actual))
    }

    private fun daysAgo(days: Int): Date {
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.DAY_OF_MONTH, -days)
        return calendar.time
    }

    @Test
    fun effectForCountsIncomeAndSpentOnOwnAccount() {
        assertAmount(
            "50",
            AccountActivity.effectFor(tx(TransactionType.INCOME, "50", accountId = 1), 1, null),
        )
        assertAmount(
            "-30",
            AccountActivity.effectFor(tx(TransactionType.SPENT, "30", accountId = 1), 1, null),
        )
    }

    @Test
    fun effectForIsZeroForOtherAccountsAndBudgetRows() {
        assertAmount(
            "0",
            AccountActivity.effectFor(tx(TransactionType.SPENT, "30", accountId = 2), 1, null),
        )
        assertAmount(
            "0",
            AccountActivity.effectFor(tx(TransactionType.SET_DAILY_BUDGET, "500", accountId = 1), 1, null),
        )
    }

    @Test
    fun effectForCountsBothTransferLegs() {
        val transfer = tx(TransactionType.TRANSFER, "100", accountId = 1, toAccountId = 2)
        assertAmount("-100", AccountActivity.effectFor(transfer, 1, null))
        assertAmount("100", AccountActivity.effectFor(transfer, 2, null))
    }

    @Test
    fun nullAccountIdResolvesToDefaultAccount() {
        val spend = tx(TransactionType.SPENT, "25", accountId = null)
        assertAmount("-25", AccountActivity.effectFor(spend, 7, defaultAccountId = 7))
        assertAmount("0", AccountActivity.effectFor(spend, 1, defaultAccountId = 7))
        assertTrue(AccountActivity.involves(spend, 7, defaultAccountId = 7))
        assertFalse(AccountActivity.involves(spend, 1, defaultAccountId = 7))
    }

    @Test
    fun involvesKeepsTransferDestinationAndSkipsBudgetRows() {
        val transfer = tx(TransactionType.TRANSFER, "100", accountId = 1, toAccountId = 2)
        assertTrue(AccountActivity.involves(transfer, 1, null))
        assertTrue(AccountActivity.involves(transfer, 2, null))
        assertFalse(
            AccountActivity.involves(
                tx(TransactionType.SET_DAILY_BUDGET, "100", accountId = 1), 1, null,
            ),
        )
    }

    @Test
    fun rowsForFiltersAndSortsNewestFirst() {
        val rows = AccountActivity.rowsFor(
            listOf(
                tx(TransactionType.SPENT, "10", accountId = 1, date = daysAgo(3)),
                tx(TransactionType.SPENT, "20", accountId = 2, date = daysAgo(1)),
                tx(TransactionType.INCOME, "30", accountId = 1, date = daysAgo(1)),
            ),
            accountId = 1,
            defaultAccountId = null,
        )
        assertEquals(listOf(BigDecimal("30"), BigDecimal("10")), rows.map { it.value })
    }

    @Test
    fun thisMonthKeepsOnlyTheCurrentCalendarMonth() {
        val rows = listOf(
            tx(TransactionType.SPENT, "10", accountId = 1, date = daysAgo(40)),
            tx(TransactionType.SPENT, "20", accountId = 1, date = Date()),
        )
        val current = AccountActivity.thisMonth(rows)
        assertTrue(current.any { it.value.compareTo(BigDecimal("20")) == 0 })
        assertFalse(current.any { it.value.compareTo(BigDecimal("10")) == 0 })
    }

    @Test
    fun monthlyNetBucketsLastMonthsNewestFirst() {
        val now = Date()
        val rows = listOf(
            tx(TransactionType.SPENT, "10", accountId = 1, date = now),
            tx(TransactionType.INCOME, "40", accountId = 1, date = now),
            tx(TransactionType.SPENT, "99", accountId = 1, date = daysAgo(400)),
        )
        val trend = AccountActivity.monthlyNet(
            rows, accountId = 1, defaultAccountId = null, months = 6, now = now,
            locale = Locale.US,
        )
        assertEquals(6, trend.size)
        val thisMonthLabel = SimpleDateFormat("MMM yy", Locale.US).format(now)
        assertEquals(thisMonthLabel, trend.first().first)
        assertAmount("30", trend.first().second)
        // Old movement outside the 6-month window is ignored.
        assertTrue(trend.drop(1).all { it.second.signum() == 0 })
    }
}
