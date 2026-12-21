package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.data.dao.BudgetPeriodDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.util.Date

// RU-02: auto-assignment (AI/keyword) must not overwrite a row the user locked
// while the assignment pass was in flight. The guard lives in the UPDATE itself.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CategoryAssignGuardTest {

    private lateinit var db: DatabaseModule
    private lateinit var transactionDao: TransactionDao
    private lateinit var budgetPeriodDao: BudgetPeriodDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = inMemoryDatabase(context)
        transactionDao = db.transactionDao()
        budgetPeriodDao = db.budgetPeriodDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun lockedTransactionKeepsUserCategory() = runTest {
        val uid = transactionDao.insertConfirmed(
            Transaction(TransactionType.SPENT, BigDecimal("10.00"), Date(), "coffee"),
        ).toInt()

        assertEquals(1, transactionDao.updateCategoryAndLock(uid, "Food", true, CategorySource.USER))
        assertEquals(0, transactionDao.updateCategoryIfUnlocked(uid, "Travel", CategorySource.AI))
        assertEquals("Food", transactionDao.getById(uid)?.category)
    }

    @Test
    fun unlockedTransactionAcceptsAutoCategory() = runTest {
        val uid = transactionDao.insertConfirmed(
            Transaction(TransactionType.SPENT, BigDecimal("10.00"), Date(), "coffee"),
        ).toInt()

        assertEquals(1, transactionDao.updateCategoryIfUnlocked(uid, "Travel", CategorySource.AI))
        assertEquals("Travel", transactionDao.getById(uid)?.category)
        assertEquals(CategorySource.AI, transactionDao.getById(uid)?.categorySource)
    }

    @Test
    fun deletedTransactionIsNotUpdated() = runTest {
        val now = Date()
        val uid = transactionDao.insertConfirmed(
            Transaction(TransactionType.SPENT, BigDecimal("10.00"), now, "coffee"),
        ).toInt()
        assertEquals(1, transactionDao.markDeletedById(uid, now.time))

        assertEquals(0, transactionDao.updateCategoryIfUnlocked(uid, "Travel", CategorySource.AI))
    }

    @Test
    fun lockedArchivedTransactionKeepsUserCategory() = runTest {
        val periodId = budgetPeriodDao.insert(
            BudgetPeriod(
                budget = BigDecimal("100.00"),
                startDate = Date(0),
                finishDate = Date(1_000),
                actualFinishDate = null,
                currencyCode = "INR",
                totalSpent = BigDecimal.ZERO,
            ),
        ).toInt()
        budgetPeriodDao.insertArchivedTransactions(
            listOf(
                ArchivedTransaction(
                    periodId = periodId,
                    type = TransactionType.SPENT,
                    value = BigDecimal("10.00"),
                    date = Date(),
                    comment = "coffee",
                ),
            ),
        )
        val uid = budgetPeriodDao.getAllArchivedNow().single().uid

        assertEquals(1, budgetPeriodDao.updateCategoryAndLock(uid, "Food", true, CategorySource.USER))
        assertEquals(0, budgetPeriodDao.updateCategoryIfUnlocked(uid, "Travel", CategorySource.AI))
        assertEquals("Food", budgetPeriodDao.getAllArchivedNow().single().category)
    }
}
