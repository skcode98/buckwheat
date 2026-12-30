package com.danilkinkin.buckwheat.wealth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WealthStoreTest {
    @Test fun settlementUsesOnlyRemainingPaymentAndReversesTogether() {
        val month = YearMonth.of(2026, 12)
        val bank = runChange(Change.Save(Entry(month, Group.ACCOUNT, balance = 500))).rows.single()
        val loan = runChange(Change.Save(Entry(month, Group.LOAN, plan = 150, actual = 50,
            account = bank.id, balance = 300, months = 3, day = 1))).rows.last()
        assertTrue(runCatching { loan.settle(101) }.isFailure)
        val paid = runChange(Change.Save(loan.settle(80)))
        assertEquals(350L, paid.rows.first().balance)
        assertEquals(220L, paid.rows.last().balance)
        assertEquals(2, paid.rows.last().months)
        assertEquals(130L, Totals(paid.rows).worth)
        assertTrue(obligations(paid.rows).isEmpty())
        val restored = runChange(Change.Restore(month, paid.history.first().id))
        assertEquals(loan, restored.rows.last())
        assertEquals(450L, restored.rows.first().balance)
    }

    @Test fun backupSurvivesHistoryLimitAndHonorsMonthLocks() {
        val month = YearMonth.of(2026, 12)
        val bank = runChange(Change.Save(Entry(month, Group.ACCOUNT, balance = 500))).rows.single()
        val backup = runChange(Change.Backup(month)).history.single { it.backup }
        repeat(7) { runChange(Change.Save(bank.copy(balance = it.toLong()))) }
        runChange(Change.Close(month))
        assertTrue(runCatching { runChange(Change.Restore(month, backup.id)) }.isFailure)
        runChange(Change.Reopen(month))
        assertTrue(runCatching { runChange(Change.Restore(month.plusMonths(1), backup.id)) }.isFailure)
        val restored = runChange(Change.Restore(month, backup.id))
        assertEquals(bank, restored.rows.single())
        assertEquals(6, restored.history.size)
    }

    private fun runChange(change: Change? = null) =
        WealthStore(ApplicationProvider.getApplicationContext()).use { it.transact(change) }

    @Test fun versionOneBalancesAndPaymentsStayIndependentAfterUpgrade() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.openOrCreateDatabase("wealth.db", 0, null).use { db ->
            db.execSQL("""CREATE TABLE entries (id INTEGER PRIMARY KEY AUTOINCREMENT,
                origin INTEGER, period TEXT, kind TEXT, title TEXT, owner TEXT, planned INTEGER,
                actual INTEGER, balance INTEGER, basis INTEGER, day INTEGER, deadline TEXT, months INTEGER)""")
            db.execSQL("CREATE TABLE closed (period TEXT PRIMARY KEY)")
            db.execSQL("INSERT INTO entries VALUES (1,0,'2026-12','ACCOUNT','Cash','',0,0,500,0,0,NULL,0)")
            db.execSQL("INSERT INTO entries VALUES (2,0,'2026-12','HOME','Rent','',100,100,0,0,1,NULL,0)")
            db.version = 1
        }
        val rows = runChange().rows
        assertEquals(500L, rows.first().balance)
        assertEquals(0L, rows.last().account)
        assertEquals(400L, runChange(Change.Save(rows.last().copy(account = 1))).rows.first().balance)
    }

    @Test fun linkedPaymentsApplyOnlyChangesAndReverseOnRemoval() {
        val month = YearMonth.of(2026, 12)
        val account = runChange(Change.Save(Entry(month, Group.ACCOUNT, balance = 500))).rows.single()
        val salary = Entry(month, Group.INCOME, actual = 800, account = account.id)
        runChange(Change.Save(salary))
        val bill = Entry(month, Group.HOME, plan = 400, actual = 100, account = account.id)
        val saved = runChange(Change.Save(bill)).rows.last()
        assertEquals(1200L, runChange().rows.first().balance)
        val paid = saved.copy(actual = saved.plan)
        repeat(2) { runChange(Change.Save(paid)) }
        assertEquals(900L, runChange().rows.first().balance)
        assertTrue(runCatching { runChange(Change.Remove(account)) }.isFailure)
        assertEquals(1300L, runChange(Change.Remove(paid)).rows.first().balance)
        assertEquals(500L, runChange(Change.Remove(runChange().rows.last())).rows.single().balance)
    }

    @Test fun transfersAreAtomicAndCopiesUseOnlyAccountsInDestinationMonth() {
        val month = YearMonth.of(2026, 12)
        val next = month.plusMonths(1)
        val cash = Entry(month, Group.ACCOUNT, balance = 500)
        val a = runChange(Change.Save(cash)).rows.single()
        val b = runChange(Change.Save(cash)).rows.last()
        val move = Entry(month, Group.TRANSFER, actual = 150, account = a.id, destination = b.id)
        val result = runChange(Change.Save(move)).rows
        assertEquals(listOf(350L, 650L), result.take(2).map { it.balance })
        assertEquals(1000L, Totals(result).worth)
        assertTrue(runCatching { runChange(Change.Save(move.copy(destination = a.id))) }.isFailure)
        assertTrue(runCatching { runChange(Change.Save(move.copy(month = next))) }.isFailure)
        assertEquals(result, runChange().rows)
        val copied = runChange(Change.Copy(next)).rows.last()
        assertEquals(a.id, copied.account)
        val changed = runChange(Change.Save(copied.copy(actual = 50))).rows
        assertEquals(listOf(300L, 700L), changed.filter { it.month == next }.take(2).map { it.balance })
        assertEquals(result, changed.take(3))
        val partial = runChange(Change.Carry(next.plusMonths(1), setOf(copied.id))).rows.last()
        assertEquals(0L, partial.account)
        assertEquals(0L, partial.destination)
    }

    @Test fun closedMonthSurvivesReloadAndRejectsWrites() {
        val month = YearMonth.of(2026, 12)
        val row = runChange(Change.Save(Entry(month, Group.HOME, actual = 450))).rows.single()
        runChange(Change.Close(month))
        assertTrue(month in runChange().closed)
        assertTrue(runCatching { runChange(Change.Remove(row)) }.exceptionOrNull() is IllegalStateException)
        runChange(Change.Reopen(month))
        assertEquals(row, runChange().rows.single())
        assertTrue(runChange(Change.Remove(row)).rows.isEmpty())
    }

    @Test fun selectiveCopyCanFinishAnExistingMonthAndRejectsDuplicateOrigins() {
        val month = YearMonth.of(2026, 12)
        val next = month.plusMonths(1)
        val bill = Entry(month, Group.HOME, name = "Rent", actual = 300, plan = 400)
        runChange(Change.Save(bill))
        val ids = runChange(Change.Save(bill)).rows.map { it.id }
        runChange(Change.Save(Entry(next, Group.INCOME, actual = 900)))
        val action = Change.Carry(next, setOf(ids.first()))
        val result = runChange(action).rows
        assertEquals(ids.last(), carryOptions(result, next).single().id)
        assertEquals(900L, Totals(result.filter { it.month == next }).left)
        assertTrue(runCatching { runChange(Change.Carry(next, ids.toSet())) }.isFailure)
        assertEquals(result, runChange().rows)
        runChange(Change.Close(next))
        assertTrue(runCatching { runChange(Change.Carry(next, setOf(ids.last()))) }.isFailure)
    }

    @Test fun copyingKeepsBothDepositsAndRenamingDoesNotDuplicateDates() {
        val month = YearMonth.of(2026, 12)
        val next = month.plusMonths(1)
        val fd = Entry(month, Group.INVEST, name = "FD", balance = 200, actual = 100)
        runChange(Change.Save(fd.copy(end = next.atDay(2))))
        runChange(Change.Save(fd.copy(end = next.atDay(5))))
        val copied = runChange(Change.Copy(next)).rows.filter { it.month == next }
        assertTrue(copied.all { it.actual == 0L && it.balance == 200L })
        assertTrue(runCatching { runChange(Change.Copy(next)) }.exceptionOrNull() is IllegalStateException)
        runChange(Change.Save(copied.first().copy(name = "Renewed", end = next.atDay(5), day = 5)))
        val dates = calendar(runChange().rows, next)
        assertEquals(3, dates.size)
        assertEquals(2, dates.count { it.maturity })
        assertTrue(dates.all { it.date == next.atDay(5) })
    }
}
