package com.danilkinkin.buckwheat.agent.tools

import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class AgentToolsFactsAnchorTest : SpendsRepositoryTestBase() {

    private val today: LocalDate = LocalDate.of(2026, 12, 27)

    // AgentTools gets its OWN fakes (the repository keeps separate ones);
    // these paths only borrow the repository for currency/period defaults.
    private val txDao = FakeTransactionDao()
    private val periodDao = FakeBudgetPeriodDao()
    private val tools by lazy {
        AgentTools(
            txDao,
            periodDao,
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
    fun periodListFactsCarryToday() = runTest {
        periodDao.insert(
            BudgetPeriod(
                budget = BigDecimal("10000"),
                startDate = LocalDate.of(2026, 12, 1).toDate(),
                finishDate = LocalDate.of(2026, 12, 31).toDate(),
                actualFinishDate = null,
                currencyCode = "INR",
                totalSpent = BigDecimal("5000"),
            ),
        )

        val facts = tools.buildFactSheet(RoutedIntent(AgentIntent.PERIOD_LIST), today).facts

        assertEquals(today.toString(), facts.getString("today"))
        val periods = facts.getJSONArray("periods")
        assertEquals(1, periods.length())
        assertEquals("10000.00", periods.getJSONObject(0).getString("budget"))
    }

    @Test
    fun yearReviewFactsCarryToday() = runTest {
        txDao.spends += tx(TransactionType.SPENT, LocalDate.of(2025, 2, 1), "1234.50")
        txDao.spends += tx(TransactionType.INCOME, LocalDate.of(2025, 3, 1), "50000")

        val routed = RoutedIntent(AgentIntent.YEAR_REVIEW, from = LocalDate.of(2025, 6, 1))
        val facts = tools.buildFactSheet(routed, today).facts

        assertEquals(today.toString(), facts.getString("today"))
        assertEquals(2025, facts.getInt("year"))
        assertEquals("1234.50", facts.getString("totalSpent"))
        assertEquals("50000.00", facts.getString("totalIncome"))
    }

    @Test
    fun whatIfFactsCarryTodayAndWindowBounds() = runTest {
        txDao.spends += tx(TransactionType.SPENT, today, "1000")
        txDao.spends += tx(TransactionType.SPENT, today.minusDays(40), "500")

        val routed = RoutedIntent(AgentIntent.WHAT_IF, percent = 10.0)
        val facts = tools.buildFactSheet(routed, today).facts

        assertEquals(today.toString(), facts.getString("today"))
        assertEquals(today.minusDays(29).toString(), facts.getString("windowFrom"))
        assertEquals(today.toString(), facts.getString("windowTo"))
        assertEquals("1000.00", facts.getString("windowSpend"))
        assertEquals("100.00", facts.getString("savingFromCut"))
        assertTrue(facts.has("monthlySavings"))
    }
}
