package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.util.Date

// Audit of the soft-delete contract on the real DAO: every normal read hides
// tombstones, while restore/purge/point-lookup still see them.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TransactionDaoSoftDeleteTest {

    private lateinit var db: DatabaseModule
    private lateinit var dao: TransactionDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = inMemoryDatabase(context)
        dao = db.transactionDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun normalReadsHideTombstones() = runTest {
        val today = Date()
        val liveSpend = dao.insertConfirmed(
            Transaction(
                type = TransactionType.SPENT,
                value = BigDecimal("10.00"),
                date = today,
                comment = "coffee",
                accountId = 1,
            ),
        ).toInt()
        val deletedSpend = dao.insertConfirmed(
            Transaction(
                type = TransactionType.SPENT,
                value = BigDecimal("20.00"),
                date = today,
                comment = "taxi",
                accountId = 1,
            ),
        ).toInt()
        val liveIncome = dao.insertConfirmed(
            Transaction(
                type = TransactionType.INCOME,
                value = BigDecimal("50.00"),
                date = Date(1_000),
                comment = "salary",
            ),
        ).toInt()
        val deletedIncome = dao.insertConfirmed(
            Transaction(
                type = TransactionType.INCOME,
                value = BigDecimal("99.00"),
                date = Date(2_000),
                comment = "bonus",
            ),
        ).toInt()

        assertEquals(1, dao.markDeletedById(deletedSpend, today.time))
        assertEquals(1, dao.markDeletedById(deletedIncome, today.time))

        assertEquals(listOf(liveSpend, liveIncome), dao.getAllNow().map { it.uid }.sorted())
        assertEquals(
            listOf(liveSpend),
            dao.getAll().first().filter { it.type == TransactionType.SPENT }.map { it.uid },
        )
        assertEquals(
            listOf(liveSpend),
            dao.getAll(TransactionType.SPENT, 0, Long.MAX_VALUE).first().map { it.uid },
        )
        assertEquals(
            listOf(liveSpend),
            dao.getAll(0, Long.MAX_VALUE).first()
                .filter { it.type == TransactionType.SPENT }
                .map { it.uid },
        )
        assertEquals(listOf(liveSpend), dao.getAllNowInRange(0, Long.MAX_VALUE)
            .filter { it.type == TransactionType.SPENT }.map { it.uid })
        assertEquals(liveSpend, dao.getRecentNow(10).first { it.type == TransactionType.SPENT }.uid)

        assertEquals(2, dao.countAllNow())
        assertEquals(0, dao.sumByTypeNow(TransactionType.SPENT).compareTo(BigDecimal("10.00")))
        assertEquals(1_000L, dao.lastIncomeDateMillis())

        val totals = dao.accountMoneyTotalsNow()
        val spendTotal = totals.single { it.type == TransactionType.SPENT.name }
        assertEquals(0, spendTotal.total.compareTo(BigDecimal("10.00")))

        assertEquals(listOf(liveSpend), dao.searchByComment("coffee", 10).map { it.uid })
        assertTrue(dao.searchByComment("taxi", 10).isEmpty())
        assertEquals(1, dao.countByComment("coffee"))
        assertEquals(0, dao.countByComment("taxi"))
        assertEquals(0, dao.sumSpentByComment("coffee").compareTo(BigDecimal("10.00")))
        assertEquals(1, dao.getUncategorizedCount().first())

        // Point lookup stays unfiltered on purpose: bill cleanup/undo need the tombstone.
        assertNotNull(dao.getById(deletedSpend))
    }

    @Test
    fun restoreAndPurgeOperateOnTombstonesOnly() = runTest {
        val now = Date()
        val uid = dao.insertConfirmed(
            Transaction(TransactionType.SPENT, BigDecimal("5.00"), now, "restore me"),
        ).toInt()

        assertEquals(1, dao.markDeletedById(uid, now.time - 31L * 24 * 60 * 60 * 1000))
        assertEquals(1, dao.restoreById(uid))
        assertNull(dao.getById(uid)?.deletedAt)
        assertTrue(dao.getDeletedBefore(Long.MAX_VALUE).isEmpty())

        assertEquals(1, dao.markDeletedById(uid, now.time - 31L * 24 * 60 * 60 * 1000))
        assertEquals(1, dao.getDeletedBefore(now.time).size)
        assertEquals(1, dao.purgeByUids(listOf(uid)))
        assertNull(dao.getById(uid))
    }
}
