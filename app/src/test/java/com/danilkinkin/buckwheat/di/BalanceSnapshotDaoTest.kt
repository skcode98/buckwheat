package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.data.entities.BalanceSnapshot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.util.Date

// BalanceSnapshotDao against the real Room schema: per-account filtering, newest-first
// ordering and the delete paths the reconcile UI uses.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BalanceSnapshotDaoTest {

    private lateinit var db: DatabaseModule
    private lateinit var dao: com.danilkinkin.buckwheat.data.dao.BalanceSnapshotDao

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        db = inMemoryDatabase(context)
        dao = db.balanceSnapshotDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun snapshot(accountId: Long, balance: String, dateMillis: Long): BalanceSnapshot =
        BalanceSnapshot(
            accountId = accountId,
            balance = BigDecimal(balance),
            date = Date(dateMillis),
            note = "note-$balance",
        )

    @Test
    fun forAccountReturnsOnlyThatAccountNewestFirst() = runBlocking {
        dao.insert(snapshot(1, "10", 1_000))
        dao.insert(snapshot(1, "30", 3_000))
        dao.insert(snapshot(1, "20", 2_000))
        dao.insert(snapshot(2, "99", 4_000))

        val rows = dao.forAccount(1).first()

        assertEquals(listOf(BigDecimal("30"), BigDecimal("20"), BigDecimal("10")), rows.map { it.balance })
    }

    @Test
    fun deleteByIdRemovesOnlyThatRow() = runBlocking {
        val first = dao.insert(snapshot(1, "10", 1_000))
        dao.insert(snapshot(1, "30", 3_000))

        dao.deleteById(first)

        assertEquals(listOf(BigDecimal("30")), dao.forAccount(1).first().map { it.balance })
    }

    @Test
    fun deleteForAccountClearsOneAccountOnly() = runBlocking {
        dao.insert(snapshot(1, "10", 1_000))
        dao.insert(snapshot(1, "20", 2_000))
        dao.insert(snapshot(2, "99", 4_000))

        dao.deleteForAccount(1)

        assertEquals(0, dao.forAccount(1).first().size)
        assertEquals(1, dao.forAccount(2).first().size)
        assertEquals(1, dao.getAllNow().size)
    }

    @Test
    fun noteAndDateSurviveRoundTrip() = runBlocking {
        dao.insert(snapshot(1, "42.50", 1_234_567))

        val row = dao.forAccount(1).first().single()

        assertEquals("note-42.50", row.note)
        assertEquals(1_234_567L, row.date.time)
        assertEquals(0, BigDecimal("42.50").compareTo(row.balance))
    }
}
