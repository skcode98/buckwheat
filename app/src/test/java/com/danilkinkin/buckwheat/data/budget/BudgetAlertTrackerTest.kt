package com.danilkinkin.buckwheat.data.budget

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.di.budgetAlertsEnabledStoreKey
import com.danilkinkin.buckwheat.di.budgetStoreKey
import com.danilkinkin.buckwheat.di.currencyStoreKey
import com.danilkinkin.buckwheat.di.finishPeriodDateStoreKey
import com.danilkinkin.buckwheat.di.spentFromDailyBudgetStoreKey
import com.danilkinkin.buckwheat.di.spentStoreKey
import com.danilkinkin.buckwheat.di.startPeriodDateStoreKey
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.util.toDate
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BudgetAlertTrackerTest {

    private lateinit var context: Context
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var tracker: BudgetAlertTracker

    private val periodStartEpochDay = 20_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        // preferencesDataStore() caches one instance per process, so clear state left over
        // by another test class before each case.
        runBlocking {
            context.budgetDataStore.edit { it.clear() }
            context.settingsDataStore.edit { it.clear() }
        }
        settingsRepository = SettingsRepository(context)
        tracker = BudgetAlertTracker(context, settingsRepository)
        runBlocking {
            context.settingsDataStore.edit { it[budgetAlertsEnabledStoreKey] = true }
        }
    }

    private suspend fun setBudgetState(
        budget: String = "1000",
        spent: String = "0",
        spentFromDailyBudget: String = "0",
        startEpochDay: Long = periodStartEpochDay,
        currency: String = "INR",
        budgetCurrency: String? = null,
    ) {
        context.budgetDataStore.edit {
            it[budgetStoreKey] = budget
            it[spentStoreKey] = spent
            it[spentFromDailyBudgetStoreKey] = spentFromDailyBudget
            it[startPeriodDateStoreKey] = LocalDate.ofEpochDay(startEpochDay).toDate().time
            it[finishPeriodDateStoreKey] = LocalDate.ofEpochDay(startEpochDay + 10).toDate().time
            it[currencyStoreKey] = currency
            if (budgetCurrency == null) {
                it.remove(budgetCurrencyStoreKey)
            } else {
                it[budgetCurrencyStoreKey] = budgetCurrency
            }
        }
    }

    @Test
    fun `each threshold notifies once per period`() = runTest {
        setBudgetState(spent = "850")
        val posted = mutableListOf<BudgetAlert>()

        tracker.checkBudgetAlert { posted += it }
        tracker.checkBudgetAlert { posted += it }
        assertEquals(listOf(80), posted.map { it.alertId })

        setBudgetState(spent = "1050")
        tracker.checkBudgetAlert { posted += it }
        tracker.checkBudgetAlert { posted += it }
        assertEquals(listOf(80, 100), posted.map { it.alertId })
    }

    @Test
    fun `spent from daily budget counts towards the progress`() = runTest {
        setBudgetState(spent = "500", spentFromDailyBudget = "350")
        val posted = mutableListOf<BudgetAlert>()

        tracker.checkBudgetAlert { posted += it }

        assertEquals(listOf(80), posted.map { it.alertId })
    }

    @Test
    fun `a new period re-arms the alerts`() = runTest {
        setBudgetState(spent = "1050")
        tracker.checkBudgetAlert { }
        assertEquals(setOf(80, 100), settingsRepository.getBudgetAlertNotified().keys)

        setBudgetState(spent = "1050", startEpochDay = periodStartEpochDay + 10)
        val posted = mutableListOf<BudgetAlert>()
        tracker.checkBudgetAlert { posted += it }

        assertEquals(listOf(100), posted.map { it.alertId })
        assertEquals(
            mapOf(
                80 to (periodStartEpochDay + 10),
                100 to (periodStartEpochDay + 10),
            ),
            settingsRepository.getBudgetAlertNotified(),
        )
    }

    @Test
    fun `old period entries are pruned`() = runTest {
        settingsRepository.setBudgetAlertNotified(mapOf(80 to 111L, 100 to 111L))
        setBudgetState(spent = "850")

        tracker.checkBudgetAlert { }

        assertEquals(mapOf(80 to periodStartEpochDay), settingsRepository.getBudgetAlertNotified())
    }

    @Test
    fun `ledger is persisted before the notification is posted`() = runTest {
        setBudgetState(spent = "1050")
        var ledgerAtNotify: Map<Int, Long>? = null

        tracker.checkBudgetAlert {
            ledgerAtNotify = settingsRepository.getBudgetAlertNotified()
        }

        assertEquals(setOf(80, 100), ledgerAtNotify?.keys)
        assertEquals(periodStartEpochDay, ledgerAtNotify?.get(100))
    }

    @Test
    fun `a currency mismatch pauses the alerts`() = runTest {
        setBudgetState(spent = "1050", currency = "INR", budgetCurrency = "EUR")
        val posted = mutableListOf<BudgetAlert>()

        tracker.checkBudgetAlert { posted += it }

        assertTrue(posted.isEmpty())
        assertTrue(settingsRepository.getBudgetAlertNotified().isEmpty())
    }

    @Test
    fun `a matching currency does not pause the alerts`() = runTest {
        setBudgetState(spent = "850", currency = "INR", budgetCurrency = "INR")
        val posted = mutableListOf<BudgetAlert>()

        tracker.checkBudgetAlert { posted += it }

        assertEquals(listOf(80), posted.map { it.alertId })
    }

    @Test
    fun `a legacy budget without a saved currency is not paused`() = runTest {
        setBudgetState(spent = "850", currency = "INR", budgetCurrency = null)
        val posted = mutableListOf<BudgetAlert>()

        tracker.checkBudgetAlert { posted += it }

        assertEquals(listOf(80), posted.map { it.alertId })
    }

    @Test
    fun `disabled alerts never notify`() = runTest {
        context.settingsDataStore.edit { it[budgetAlertsEnabledStoreKey] = false }
        setBudgetState(spent = "1050")
        val posted = mutableListOf<BudgetAlert>()

        tracker.checkBudgetAlert { posted += it }

        assertTrue(posted.isEmpty())
        assertTrue(settingsRepository.getBudgetAlertNotified().isEmpty())
    }

    @Test
    fun `resync drops levels the counters no longer justify`() = runTest {
        setBudgetState(spent = "1050")
        tracker.checkBudgetAlert { }

        setBudgetState(spent = "500")
        tracker.resyncBudgetAlertNotified()
        assertTrue(settingsRepository.getBudgetAlertNotified().isEmpty())

        settingsRepository.setBudgetAlertNotified(
            mapOf(80 to periodStartEpochDay, 100 to periodStartEpochDay),
        )
        setBudgetState(spent = "850")
        tracker.resyncBudgetAlertNotified()
        assertEquals(mapOf(80 to periodStartEpochDay), settingsRepository.getBudgetAlertNotified())
    }
}
