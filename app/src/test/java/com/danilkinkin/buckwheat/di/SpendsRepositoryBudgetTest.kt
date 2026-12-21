package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.data.budget.BudgetScope
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_MONTHLY
import com.danilkinkin.buckwheat.data.budget.budgetAccountIdsStoreKey
import com.danilkinkin.buckwheat.data.budget.budgetCurrencyStoreKey
import com.danilkinkin.buckwheat.data.budget.budgetPeriodTypeStoreKey
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.util.toDate
import com.danilkinkin.buckwheat.util.toLocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class SpendsRepositoryBudgetTest : SpendsRepositoryTestBase() {

    private val context: Context get() = ApplicationProvider.getApplicationContext<Context>()
    private val settingsRepository: SettingsRepository get() = SettingsRepository(context)

    private suspend fun enableBudgetAlerts() {
        context.settingsDataStore.edit { it[budgetAlertsEnabledStoreKey] = true }
    }

    private fun spendOf(value: Long, accountId: Long? = null) = Transaction(
        type = TransactionType.SPENT,
        value = value.toBigDecimal(),
        date = currentDateUseCase.value,
        comment = "",
        accountId = accountId,
    )

    private fun finishDate(days: Long = 9) =
        currentDateUseCase.value.toLocalDate().plusDays(days).toDate()

    // Check budget set correctly
    @Test
    fun setBudgetTest() = runTest {
        setBudget()

        assert(spendsRepository.getBudget().first() == 1000.toBigDecimal().setScale(2))
        assert(spendsRepository.nextDayBudget() == 100.toBigDecimal().setScale(2))
    }

    // Check budget set correctly distribute after change day
    @Test
    fun reCalcBudgetAfterChangeDayTest() = runTest {
        setBudget()
        rewindTime(1)

        assert(spendsRepository.howMuchNotSpent() == 200.toBigDecimal().setScale(2))

        distributeBudget()

        assert(spendsRepository.getBudget().first() == 1000.toBigDecimal().setScale(2))
        assert(spendsRepository.nextDayBudget() == 111.11.toBigDecimal().setScale(2))
    }

    // Check budget set correctly distribute after change few days
    @Test
    fun reCalcBudgetAfterSkipFewDayTest() = runTest {
        setBudget()
        rewindTime(2)

        assert(spendsRepository.howMuchNotSpent() == 300.toBigDecimal().setScale(2))

        distributeBudget()

        assert(spendsRepository.getBudget().first() == 1000.toBigDecimal().setScale(2))
        assert(spendsRepository.nextDayBudget() == 125.toBigDecimal().setScale(2))
    }

    @Test
    fun setBudgetStoresCurrencyAndClearsAlertLedger() = runTest {
        enableBudgetAlerts()
        context.budgetDataStore.edit { it[currencyStoreKey] = "INR" }
        settingsRepository.setBudgetAlertNotified(mapOf(80 to 1L))

        setBudget()

        assertEquals(
            "INR",
            context.budgetDataStore.data.first()[budgetCurrencyStoreKey],
        )
        assertTrue(settingsRepository.getBudgetAlertNotified().isEmpty())
    }

    @Test
    fun currencyMismatchPausesBudgetAlerts() = runTest {
        enableBudgetAlerts()
        setBudget()
        context.budgetDataStore.edit {
            it[budgetCurrencyStoreKey] = "EUR"
            it[currencyStoreKey] = "INR"
        }

        spendsRepository.addSpent(spendOf(900))

        assertTrue(settingsRepository.getBudgetAlertNotified().isEmpty())
    }

    @Test
    fun addSpentRecordsEachBudgetThresholdOnce() = runTest {
        enableBudgetAlerts()
        setBudget()

        spendsRepository.addSpent(spendOf(900))
        assertEquals(setOf(80), settingsRepository.getBudgetAlertNotified().keys)

        spendsRepository.addSpent(spendOf(50))
        assertEquals(setOf(80), settingsRepository.getBudgetAlertNotified().keys)

        spendsRepository.addSpent(spendOf(100))
        assertEquals(setOf(80, 100), settingsRepository.getBudgetAlertNotified().keys)
    }

    @Test
    fun removeSpentResyncsBudgetAlertLedger() = runTest {
        enableBudgetAlerts()
        setBudget()
        val spend = spendOf(900)
        spendsRepository.addSpent(spend)
        assertEquals(setOf(80), settingsRepository.getBudgetAlertNotified().keys)

        spendsRepository.removeSpent(spend)

        assertTrue(settingsRepository.getBudgetAlertNotified().isEmpty())
    }

    @Test
    fun setBudgetPersistsTheScope() = runTest {
        val account = spendsRepository.createAccount("A", AccountType.CASH)

        spendsRepository.setBudget(
            newBudget = 1000.toBigDecimal(),
            newFinishDate = finishDate(),
            scope = BudgetScope(periodType = PERIOD_TYPE_MONTHLY, accountIds = account.toString()),
        )

        val prefs = context.budgetDataStore.data.first()
        assertEquals(PERIOD_TYPE_MONTHLY, prefs[budgetPeriodTypeStoreKey])
        assertEquals(account.toString(), prefs[budgetAccountIdsStoreKey])
    }

    @Test
    fun outOfScopeAccountSpendDoesNotMoveCounters() = runTest {
        val accountA = spendsRepository.createAccount("A", AccountType.CASH)
        val accountB = spendsRepository.createAccount("B", AccountType.CASH)
        spendsRepository.setBudget(
            newBudget = 1000.toBigDecimal(),
            newFinishDate = finishDate(),
            scope = BudgetScope(accountIds = accountA.toString()),
        )

        spendsRepository.addSpent(spendOf(100, accountB))
        assertEquals(BigDecimal("0.00"), spendsRepository.getPeriodSpent().first())

        spendsRepository.addSpent(spendOf(150, accountA))
        assertEquals(150.toBigDecimal().setScale(2), spendsRepository.getPeriodSpent().first())
    }

    @Test
    fun movingASpendOutOfScopeRebuildsCounters() = runTest {
        val accountA = spendsRepository.createAccount("A", AccountType.CASH)
        val accountB = spendsRepository.createAccount("B", AccountType.CASH)
        spendsRepository.setBudget(
            newBudget = 1000.toBigDecimal(),
            newFinishDate = finishDate(),
            scope = BudgetScope(accountIds = accountA.toString()),
        )
        val spend = spendOf(200, accountA)
        spendsRepository.addSpent(spend)
        assertEquals(200.toBigDecimal().setScale(2), spendsRepository.getPeriodSpent().first())

        val moved = spend.copy(accountId = accountB).also { it.uid = spend.uid }
        spendsRepository.editSpent(spend, moved)

        assertEquals(BigDecimal("0.00"), spendsRepository.getPeriodSpent().first())
    }

    @Test
    fun archivedPeriodTotalSpentRespectsAccountScope() = runTest {
        val accountA = spendsRepository.createAccount("A", AccountType.CASH)
        val accountB = spendsRepository.createAccount("B", AccountType.CASH)
        val periodStart = currentDateUseCase.value.toLocalDate().minusDays(2).toDate()
        spendsRepository.setBudget(
            newBudget = 1000.toBigDecimal(),
            newFinishDate = finishDate(),
            newStartDate = periodStart,
            scope = BudgetScope(accountIds = accountA.toString()),
        )
        // Yesterday's rows are inside the period and before the next period's start,
        // so they are archived when the new period begins today.
        val yesterday = currentDateUseCase.value.toLocalDate().minusDays(1).toDate()
        spendsRepository.addSpent(
            Transaction(TransactionType.SPENT, 100.toBigDecimal(), yesterday, "", accountId = accountA),
        )
        spendsRepository.addSpent(
            Transaction(TransactionType.SPENT, 50.toBigDecimal(), yesterday, "", accountId = accountB),
        )

        spendsRepository.setBudget(
            newBudget = 2000.toBigDecimal(),
            newFinishDate = finishDate(),
            scope = BudgetScope(accountIds = accountA.toString()),
        )

        val archived = budgetPeriodDao.getAllNow().first()
        assertEquals(100.toBigDecimal(), archived.totalSpent)
        assertEquals(accountA.toString(), archived.accountIds)
    }
}
