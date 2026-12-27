package com.danilkinkin.buckwheat.agent.tools

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.FakeAccountDao
import com.danilkinkin.buckwheat.di.FakeBudgetPeriodDao
import com.danilkinkin.buckwheat.di.FakeRecurringDao
import com.danilkinkin.buckwheat.di.FakeSavingsGoalDao
import com.danilkinkin.buckwheat.di.FakeTransactionDao
import com.danilkinkin.buckwheat.di.SpendsRepositoryTestBase
import com.danilkinkin.buckwheat.util.toDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class AgentToolsStatsTest : SpendsRepositoryTestBase() {

    private val today: LocalDate = LocalDate.of(2026, 12, 27)

    // AgentTools gets its OWN fakes (the repository keeps separate ones);
    // these paths only borrow the repository for currency/period defaults.
    private val txDao = FakeTransactionDao()
    private val tools by lazy {
        AgentTools(
            txDao,
            FakeBudgetPeriodDao(),
            FakeSavingsGoalDao(),
            FakeRecurringDao(),
            FakeAccountDao(),
            spendsRepository,
        )
    }

    private fun tx(type: TransactionType, day: LocalDate, amount: String) = Transaction(
        type = type,
        value = BigDecimal(amount),
        date = day.toDate(),
        comment = "test row",
    )

    @Test
    fun spendSummaryCarriesRangeStatsForYesterday() = runTest {
        val yesterday = today.minusDays(1)
        txDao.spends += tx(TransactionType.SPENT, yesterday, "200")
        txDao.spends += tx(TransactionType.SPENT, yesterday, "100")
        txDao.spends += tx(TransactionType.INCOME, yesterday, "5000")
        txDao.spends += tx(TransactionType.SPENT, today.minusDays(10), "999")

        val routed = IntentRouter.route("How much did I spend yesterday?", today)
        assertEquals(AgentIntent.SPEND_SUMMARY, routed.intent)
        val facts = tools.buildFactSheet(routed, today).facts

        assertEquals(today.toString(), facts.getString("today"))
        assertEquals(yesterday.toString(), facts.getString("from"))
        assertEquals(yesterday.toString(), facts.getString("to"))
        assertEquals("300.00", facts.getString("totalSpent"))
        assertEquals(2, facts.getInt("transactionCount"))
        assertEquals("300.00", facts.getString("averagePerDay"))
        assertEquals("5000.00", facts.getString("totalIncome"))
        assertEquals("4700.00", facts.getString("net"))
        assertEquals("200.00", facts.getString("largestExpense"))
        assertEquals(yesterday.toString(), facts.getString("largestExpenseDate"))
    }

    @Test
    fun spendSummaryAveragePerDayOverExplicitWeek() = runTest {
        txDao.spends += tx(TransactionType.SPENT, today, "700")

        val routed = RoutedIntent(
            AgentIntent.SPEND_SUMMARY,
            from = today.minusDays(6),
            to = today,
        )
        val facts = tools.buildFactSheet(routed, today).facts

        assertEquals("700.00", facts.getString("totalSpent"))
        assertEquals("100.00", facts.getString("averagePerDay"))
        assertEquals("0.00", facts.getString("totalIncome"))
        assertEquals("-700.00", facts.getString("net"))
        assertEquals("700.00", facts.getString("largestExpense"))
        assertEquals(today.toString(), facts.getString("largestExpenseDate"))
    }

    @Test
    fun incomeFactsCarryAveragePerDay() = runTest {
        txDao.spends += tx(TransactionType.INCOME, today, "700")

        val routed = RoutedIntent(
            AgentIntent.INCOME,
            from = today.minusDays(6),
            to = today,
        )
        val facts = tools.buildFactSheet(routed, today).facts

        assertEquals("700.00", facts.getString("totalIncome"))
        assertEquals("700.00", facts.getString("averageIncome"))
        assertEquals("100.00", facts.getString("averagePerDay"))
    }
}
