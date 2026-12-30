package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.data.budget.BudgetAlertTracker
import com.danilkinkin.buckwheat.data.categories.CategoryAssigner
import com.danilkinkin.buckwheat.data.categories.CategoryAssignmentScheduler
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.settingsDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BulkSpentOperationsTest {

    private val currentDateUseCase = FakeGetCurrentDateUseCase()
    private val budgetPeriodDao = FakeBudgetPeriodDao()
    private val transactionDao = FakeTransactionDao()

    private lateinit var spendsRepository: SpendsRepository

    @Before
    fun init() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        kotlinx.coroutines.runBlocking {
            context.budgetDataStore.edit { it.clear() }
            context.settingsDataStore.edit { it.clear() }
        }
        transactionDao.spends.clear()
        val db = inMemoryDatabase(context)
        val categoryAssigner = CategoryAssigner(context, transactionDao, budgetPeriodDao, db)
        spendsRepository = SpendsRepository(
            context = context,
            transactionDao,
            FakeSavedTagDao(),
            FakeSavedCategoryDao(),
            budgetPeriodDao,
            currentDateUseCase,
            CategoryAssignmentScheduler(categoryAssigner),
            categoryAssigner,
            CategoryCapTracker(context, SettingsRepository(context), transactionDao),
            BudgetCalculator(context, currentDateUseCase),
            FakeAccountDao(),
            db,
            db.billDetailDao(),
            BudgetAlertTracker(context, SettingsRepository(context)),
        )
    }

    private fun spend(uid: Int, value: Long): Transaction =
        Transaction(
            type = TransactionType.SPENT,
            value = BigDecimal(value),
            date = currentDateUseCase.value,
            comment = "tx$uid",
        ).also { it.uid = uid }

    private suspend fun setBudget() {
        spendsRepository.setBudget(
            BigDecimal(1000),
            java.util.Date(currentDateUseCase.value.time + 9L * 24 * 3600 * 1000),
        )
    }

    @Test
    fun `bulk category update persists per transaction`() = runTest {
        setBudget()
        val first = spend(1, 100)
        val second = spend(2, 200)
        spendsRepository.addSpent(first)
        spendsRepository.addSpent(second)

        spendsRepository.setSpentCategory(first, "Food")
        spendsRepository.setSpentCategory(second, null)

        val rows = transactionDao.spends.associate { it.comment to it.category }
        assertEquals("Food", rows["tx1"])
        assertNull(rows["tx2"])
        assertEquals(
            CategorySource.USER,
            transactionDao.spends.first { it.comment == "tx1" }.categorySource,
        )
        assertNull(transactionDao.spends.first { it.comment == "tx2" }.categorySource)
    }

    @Test
    fun `bulk remove tombstones rows and undo restores them exactly`() = runTest {
        setBudget()
        val first = spend(1, 100)
        val second = spend(2, 200)
        spendsRepository.addSpent(first)
        spendsRepository.addSpent(second)
        // setBudget also writes a SET_DAILY_BUDGET marker row; only our spends count here.
        assertEquals(2, transactionDao.spends.count { it.comment in setOf("tx1", "tx2") })

        val batch = spendsRepository.removeSpendsBulk(listOf(first, second))!!

        // Rows stay as tombstones (same uid, hidden from every normal query) until purge.
        assertEquals(2, transactionDao.spends.count { it.comment in setOf("tx1", "tx2") && it.isDeleted })
        assertEquals(0, transactionDao.getAllNow().count { it.comment in setOf("tx1", "tx2") })
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.budgetDataStore.data.first()
        assertEquals(
            0,
            BigDecimal.ZERO.compareTo(prefs[spentFromDailyBudgetStoreKey]!!.toBigDecimal()),
        )

        spendsRepository.undoRemove(batch)

        assertEquals(2, transactionDao.getAllNow().count { it.comment in setOf("tx1", "tx2") })
        assertEquals(0, transactionDao.spends.count { it.isDeleted })
        val restored = context.budgetDataStore.data.first()
        assertEquals(
            0,
            BigDecimal(300).compareTo(restored[spentFromDailyBudgetStoreKey]!!.toBigDecimal()),
        )
    }

    @Test
    fun `bulk undo restores removed rows without overwriting newer spending`() = runTest {
        setBudget()
        val first = spend(1, 100)
        val second = spend(2, 200)
        spendsRepository.addSpent(first)
        spendsRepository.addSpent(second)
        val batch = spendsRepository.removeSpendsBulk(listOf(first, second))!!

        val newer = spend(3, 20)
        spendsRepository.addSpent(newer)
        spendsRepository.undoRemove(batch)

        val rows = transactionDao.getAllNow().filter { it.comment in setOf("tx1", "tx2", "tx3") }
        assertEquals(3, rows.size)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val restored = context.budgetDataStore.data.first()
        assertEquals(
            0,
            BigDecimal(320).compareTo(restored[spentFromDailyBudgetStoreKey]!!.toBigDecimal()),
        )
    }
}
