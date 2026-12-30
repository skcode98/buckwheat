package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.billbreakdown.data.BillImageStore
import com.danilkinkin.buckwheat.billbreakdown.data.BillRepository
import com.danilkinkin.buckwheat.billbreakdown.data.PendingBillDraftStore
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.budget.BudgetAlertTracker
import com.danilkinkin.buckwheat.data.categories.CategoryAssigner
import com.danilkinkin.buckwheat.data.categories.CategoryAssignmentScheduler
import com.danilkinkin.buckwheat.settings.RecurringPaymentsViewModel
import com.danilkinkin.buckwheat.settingsDataStore
import kotlinx.coroutines.runBlocking

// Shared fixtures for Robolectric Compose UI tests: real ViewModels wired to in-memory
// fake DAOs so interactions (confirm/skip, mode selection) exercise production logic.
data class TestUiHarness(
    val spendsViewModel: SpendsViewModel,
    val recurringPaymentsViewModel: RecurringPaymentsViewModel,
    val transactionDao: FakeTransactionDao,
    val settingsRepository: SettingsRepository,
    val spendsRepository: SpendsRepository,
)

fun buildTestUiHarness(): TestUiHarness {
    val context = ApplicationProvider.getApplicationContext<Context>()
    // preferencesDataStore() caches one DataStore per process; clear it so a previously run UI
    // test cannot leave settings (e.g. the recurring auto-apply mode) behind.
    runBlocking {
        context.budgetDataStore.edit { it.clear() }
        context.settingsDataStore.edit { it.clear() }
    }
    val transactionDao = FakeTransactionDao()
    val budgetPeriodDao = FakeBudgetPeriodDao()
    val settingsRepository = SettingsRepository(context)
    val currentDateUseCase = FakeGetCurrentDateUseCase()
    val sqlDb = inMemoryDatabase(context)
    val categoryAssigner = CategoryAssigner(context, transactionDao, budgetPeriodDao, sqlDb)
    val spendsRepository = SpendsRepository(
        context = context,
        transactionDao = transactionDao,
        savedTagDao = FakeSavedTagDao(),
        savedCategoryDao = FakeSavedCategoryDao(),
        budgetPeriodDao = budgetPeriodDao,
        getCurrentDateUseCase = currentDateUseCase,
        categoryAssignmentScheduler = CategoryAssignmentScheduler(categoryAssigner),
        categoryAssigner = categoryAssigner,
        categoryCapTracker = CategoryCapTracker(context, settingsRepository, transactionDao),
        budgetCalculator = BudgetCalculator(context, currentDateUseCase),
        accountDao = FakeAccountDao(),
        db = sqlDb,
        billDetailDao = sqlDb.billDetailDao(),
        budgetAlertTracker = BudgetAlertTracker(context, settingsRepository),
    )
    return TestUiHarness(
        spendsViewModel = SpendsViewModel(
            context = context,
            savedStateHandle = SavedStateHandle(),
            spendsRepository = spendsRepository,
            recurringDao = FakeRecurringDao(),
            settingsRepository = settingsRepository,
            billRepository = BillRepository(
                sqlDb,
                sqlDb.billDetailDao(),
                sqlDb.billItemDao(),
                sqlDb.transactionDao(),
                BillImageStore(context),
            ),
            pendingBillDraftStore = PendingBillDraftStore(),
        ),
        recurringPaymentsViewModel = RecurringPaymentsViewModel(
            recurringDao = FakeRecurringDao(),
            settingsRepository = settingsRepository,
            spendsRepository = spendsRepository,
        ),
        transactionDao = transactionDao,
        settingsRepository = settingsRepository,
        spendsRepository = spendsRepository,
    )
}
