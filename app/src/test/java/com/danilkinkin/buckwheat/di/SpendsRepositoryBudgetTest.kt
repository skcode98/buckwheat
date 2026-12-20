package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.data.budget.budgetCurrencyStoreKey
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.settingsDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendsRepositoryBudgetTest : SpendsRepositoryTestBase() {

    private val context: Context get() = ApplicationProvider.getApplicationContext<Context>()
    private val settingsRepository: SettingsRepository get() = SettingsRepository(context)

    private suspend fun enableBudgetAlerts() {
        context.settingsDataStore.edit { it[budgetAlertsEnabledStoreKey] = true }
    }

    private fun spendOf(value: Long) = Transaction(
        type = TransactionType.SPENT,
        value = value.toBigDecimal(),
        date = currentDateUseCase.value,
        comment = "",
    )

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
}
