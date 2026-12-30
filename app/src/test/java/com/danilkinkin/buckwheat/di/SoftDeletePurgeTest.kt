package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.billbreakdown.data.BillDetail
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.data.budget.BudgetAlertTracker
import com.danilkinkin.buckwheat.data.categories.CategoryAssigner
import com.danilkinkin.buckwheat.data.categories.CategoryAssignmentScheduler
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.util.DAY
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.math.BigDecimal
import java.util.Date

// Purge contract: only tombstones older than the retention window disappear, together
// with their bill rows and receipt files; live rows and recent tombstones stay.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SoftDeletePurgeTest {

    private val currentDateUseCase = FakeGetCurrentDateUseCase()
    private val budgetPeriodDao = FakeBudgetPeriodDao()
    private val transactionDao = FakeTransactionDao()

    private lateinit var context: Context
    private lateinit var db: DatabaseModule
    private lateinit var spendsRepository: SpendsRepository

    @Before
    fun init() {
        context = ApplicationProvider.getApplicationContext()
        runBlocking {
            context.budgetDataStore.edit { it.clear() }
            context.settingsDataStore.edit { it.clear() }
        }
        transactionDao.spends.clear()
        db = inMemoryDatabase(context)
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

    @After
    fun tearDown() {
        db.close()
    }

    private fun spend(uid: Int, value: Long, date: Date): Transaction =
        Transaction(
            type = TransactionType.SPENT,
            value = BigDecimal(value),
            date = date,
            comment = "tx$uid",
        ).also { it.uid = uid }

    @Test
    fun purgeRemovesOnlyExpiredTombstonesWithBillAndReceipt() = runTest {
        val now = Date()
        val live = spend(1, 10, now)
        val expired = spend(2, 20, now)
        val recent = spend(3, 30, now)
        transactionDao.spends += listOf(live, expired, recent)
        transactionDao.markDeletedById(expired.uid, now.time - 31L * DAY)
        transactionDao.markDeletedById(recent.uid, now.time - DAY)

        val receipt = File(context.filesDir, "bills/expired.jpg").apply {
            parentFile?.mkdirs()
            writeText("receipt")
        }
        val billId = db.billDetailDao().insert(
            BillDetail(
                parentTransactionId = expired.uid,
                billDate = now,
                receiptImagePath = "bills/expired.jpg",
            ),
        )

        val purged = spendsRepository.purgeDeletedTransactions(now)

        assertEquals(1, purged)
        assertNull(transactionDao.getById(expired.uid))
        assertNotNull(transactionDao.getById(recent.uid))
        assertNotNull(transactionDao.getById(live.uid))
        assertNull(db.billDetailDao().getById(billId))
        assertFalse(receipt.exists())
    }
}
