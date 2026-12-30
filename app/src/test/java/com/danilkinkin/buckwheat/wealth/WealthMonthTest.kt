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
class WealthMonthTest {
    private val jan = YearMonth.of(2026, 1)

    @Test fun automaticPlansDoNotPostMoneyOrRepeatAfterUndo() {
        WealthStore(ApplicationProvider.getApplicationContext()).use { store ->
            store.transact(Change.Save(Entry(jan, Group.HOME, name = "Rent", day = 3, plan = 300, actual = 300)))
            store.transact(Change.Automation(jan, true))
            val feb = jan.plusMonths(1)
            val prepared = store.transact(null, feb)
            assertEquals(0L, prepared.rows.single { it.month == feb }.actual)
            assertEquals(prepared.rows, store.transact(null, feb).rows)
            store.transact(Change.Restore(feb, prepared.history.first().id))
            assertEquals(1, store.transact(null, feb).rows.size)
        }
    }

    @Test fun salaryThroughEncryptedRecovery() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        WealthStore(app).use { store ->
            fun save(row: Entry) = store.transact(Change.Save(row)).rows
            save(Entry(jan, Group.ACCOUNT, name = "Bank", balance = 10000))
            save(Entry(jan, Group.ACCOUNT, name = "Cash"))
            val income = save(Entry(jan, Group.INCOME, name = "Salary", day = 5, plan = 50000, actual = 50000, account = 1))
            assertEquals(60000L, income.first().balance)
            assertEquals(50000L, PlanReport(income).available)
            val rent = save(Entry(jan, Group.HOME, name = "Rent", day = 2, plan = 15000, actual = 16000, account = 1))
            assertEquals(44000L, rent.first().balance)
            assertEquals(1000L, PlanReport(rent).overBudget)
            val sip = save(Entry(jan, Group.INVEST, name = "SIP", plan = 5000, day = 6, account = 1).settle())
            assertEquals(5000L, sip.last().balance)
            val paid = save(Entry(jan, Group.LOAN, name = "Loan", day = 7, balance = 30000,
                plan = 4000, account = 1, months = 10).settle(3000))
            assertEquals(27000L, paid.last().balance)
            assertEquals(35000L, paid.first().balance)
            val moved = save(Entry(jan, Group.TRANSFER, name = "ATM", actual = 5000, account = 1, destination = 2))
            assertEquals(Totals(paid).worth, Totals(moved).worth)
            val corrected = save(rent.last().copy(actual = 15000))
            assertEquals(31000L, corrected.first().balance)
            assertEquals(14000L, Totals(corrected).worth)
            val closed = store.transact(Change.Close(jan, true))
            val feb = closed.rows.filter { it.month == jan.plusMonths(1) }
            assertEquals(14000L, Totals(feb).worth)
            assertEquals(0L, feb.sumOf { it.actual })
            assertEquals(15000L, PaydayPlan(feb).beforeSalary)
            assertEquals(57000L, PaydayPlan(feb).threeMonths)
            val password = "test-month-archive"
            val bytes = encodeWealth(closed, password)
            val restored = decodeWealth(bytes, password)
            assertEquals(closed.rows, restored.rows)
            assertEquals(closed.closed, restored.closed)
            assertTrue(runCatching { decodeWealth(bytes.copyOf(bytes.size / 2), password) }.isFailure)
        }
    }

    @Test fun statementDatesClampAndCardSettlementReducesDebtOnce() {
        val card = Entry(jan.plusMonths(2), Group.LOAN, name = "Card", day = 8, statementDay = 31,
            plan = 300, balance = 500)
        assertEquals("2026-02-28", card.statementDate.toString())
        assertEquals("2026-02-01", card.cycleStart.toString())
        assertEquals(200L, card.settle().balance)
        val next = recurring(listOf(card.settle()), card.month.plusMonths(1)).single().next()
        assertEquals(200L, next.plan)
        assertEquals(31, next.statementDay)
    }
}
