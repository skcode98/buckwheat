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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class AgentToolsSearchTest : SpendsRepositoryTestBase() {

    private val today: LocalDate = LocalDate.of(2026, 12, 27)

    // AgentTools gets its OWN transaction fake (the repository keeps a separate one);
    // the search path only borrows the repository for currency/period defaults.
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

    private fun panipuri(day: LocalDate, amount: String) = Transaction(
        type = TransactionType.SPENT,
        value = BigDecimal(amount),
        date = day.toDate(),
        comment = "Panipuri stall",
    )

    @Test
    fun datedMerchantSearchOnlyMatchesWithinTheNamedDay() = runTest {
        txDao.spends += panipuri(today.minusDays(1), "250.00")
        txDao.spends += panipuri(today.minusDays(10), "999.00")

        val routed = IntentRouter.route("How much did I spend on panipuri yesterday?", today)
        val facts = tools.buildFactSheet(routed, today).facts

        assertEquals(today.toString(), facts.getString("today"))
        assertEquals(today.minusDays(1).toString(), facts.getString("from"))
        assertEquals(today.minusDays(1).toString(), facts.getString("to"))
        assertEquals(1, facts.getInt("foundCount"))
        assertEquals("250.00", facts.getString("totalMatched"))
        assertEquals(1, facts.getJSONArray("transactions").length())
    }

    @Test
    fun undatedMerchantSearchStaysAllTimeWithoutRangeFacts() = runTest {
        txDao.spends += panipuri(today.minusDays(1), "250.00")
        txDao.spends += panipuri(today.minusDays(10), "999.00")

        val routed = IntentRouter.route("How much did I spend on panipuri?", today)
        val facts = tools.buildFactSheet(routed, today).facts

        assertEquals(today.toString(), facts.getString("today"))
        assertFalse(facts.has("from"))
        assertFalse(facts.has("to"))
        assertEquals(2, facts.getInt("foundCount"))
        assertEquals("1249.00", facts.getString("totalMatched"))
        assertTrue(facts.getJSONArray("transactions").length() == 2)
    }
}
