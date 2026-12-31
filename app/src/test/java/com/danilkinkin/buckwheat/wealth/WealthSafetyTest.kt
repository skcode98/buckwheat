package com.danilkinkin.buckwheat.wealth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WealthSafetyTest {
    private val month = YearMonth.of(2026, 1)
    private val bank = Entry(month, Group.ACCOUNT, name = "Bank", balance = 500, basis = 100)
    private val bill = Entry(month, Group.HOME, name = "Rent", plan = 200, day = 31)

    @Test fun rolloverPreservesHoldingsWithoutRepeatingOneOffContributions() {
        val shares = Entry(month, Group.INVEST, 1, "Equity", balance = 250, basis = 200, plan = 100, actual = 100)
        val overdue = Entry(month, Group.LOAN, 2, "Debt", balance = 50, end = month.atEndOfMonth(), day = 2, plan = 50)
        val carried = recurring(listOf(shares, overdue), month.plusMonths(1)).map { it.next() }
        assertEquals(200L, Totals(carried).worth)
        assertEquals(0L, carried.sumOf { it.plan + it.actual })
        assertTrue(calendar(carried, month.plusMonths(1)).isEmpty())
    }

    @Test fun protectsReservesAndSavingsAndCapsAtReceivedIncome() {
        val rows = listOf(bank, bill, Entry(month, Group.SAVING, actual = 50))
        assertEquals(150L, PlanReport(rows).available)
        assertEquals(50L, PlanReport(rows + Entry(month, Group.INCOME, actual = 300)).available)
        assertEquals(-50L, PlanReport(rows + bank.copy(balance = -200, basis = 0)).available)
    }

    @Test fun closingCanStartNextMonthWithoutPayingBillsOrRevivingLoans() {
        WealthStore(ApplicationProvider.getApplicationContext()).use { store ->
            store.transact(Change.Save(bank))
            store.transact(Change.Save(bill.copy(account = 1, actual = 200)))
            val loan = bill.copy(group = Group.LOAN, balance = 0)
            assertTrue(runCatching { store.transact(Change.Save(loan)) }.isFailure)
            assertTrue(runCatching { Book(listOf(loan.copy(id = 1))).validateArchive() }.isFailure)
            store.transact(Change.Save(loan.copy(actual = loan.plan)))
            val next = month.plusMonths(1)
            val result = store.transact(Change.Close(month, true)).rows.filter { it.month == next }
            assertEquals(2, result.size)
            assertEquals(300L, result.first().balance)
            assertEquals(1L, result.last().account)
            assertEquals(0L, result.last().actual)
            assertEquals(28, result.last().due!!.dayOfMonth)
            store.transact(Change.Reopen(month))
            assertTrue(runCatching { store.transact(Change.Close(month, true)) }.isFailure)
            assertFalse(month in store.transact(null).closed)
        }
    }

    @Test fun encryptedArchiveRestoresLinksLocksAndRejectsOverwrite() {
        val book = Book(listOf(bank.copy(id = 1), bill.copy(id = 2, account = 1)), setOf(month))
        val password = "demo-test-passphrase"
        val bytes = encodeWealth(book, password)
        assertTrue(runCatching { decodeWealth(bytes, "wrong") }.isFailure)
        val decoded = decodeWealth(bytes, password)
        WealthStore(ApplicationProvider.getApplicationContext()).use { store ->
            val restored = store.importEmpty(decoded)
            assertEquals(book.rows, restored.rows)
            assertEquals(book.closed, restored.closed)
            assertTrue(runCatching { store.importEmpty(decoded) }.isFailure)
        }
        bytes[bytes.lastIndex] = (bytes.last() + 1).toByte()
        assertTrue(runCatching { decodeWealth(bytes, password) }.isFailure)
    }
}
