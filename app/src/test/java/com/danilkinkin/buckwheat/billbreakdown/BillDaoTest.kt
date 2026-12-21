package com.danilkinkin.buckwheat.billbreakdown

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.billbreakdown.data.BillDetail
import com.danilkinkin.buckwheat.billbreakdown.data.BillItem
import com.danilkinkin.buckwheat.billbreakdown.data.BillVerificationStatus
import com.danilkinkin.buckwheat.billbreakdown.data.escapeLike
import com.danilkinkin.buckwheat.di.DatabaseModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.util.Calendar
import java.util.Date

// Bill tables on the JVM: unique parent index, item cascade, search/filter SQL and the
// reparent path SpendsRepository relies on.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BillDaoTest {

    private lateinit var db: DatabaseModule

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DatabaseModule::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun bill(parentUid: Int, merchant: String? = "DMART", date: Date = Date(1_700_000_000_000)) =
        BillDetail(parentTransactionId = parentUid, merchantName = merchant, billDate = date)

    private fun localDate(year: Int, month: Int, day: Int, hour: Int = 0): Date =
        Calendar.getInstance().apply {
            clear()
            set(year, month, day, hour, 0, 0)
        }.time

    private fun item(billId: Long, name: String, total: String, category: String? = null, position: Int = 0) =
        BillItem(
            billDetailId = billId,
            itemName = name,
            category = category,
            unitPrice = BigDecimal(total),
            lineTotal = BigDecimal(total),
            position = position,
        )

    @Test
    fun oneBillPerParentEnforcedByUniqueIndex() = runBlocking {
        val dao = db.billDetailDao()
        dao.insert(bill(1))
        try {
            dao.insert(bill(1))
            fail("expected a unique-index violation")
        } catch (_: Exception) {
            // expected
        }
        assertEquals(1, dao.getAll().size)
    }

    @Test
    fun itemsCascadeWhenBillDeleted() = runBlocking {
        val billId = db.billDetailDao().insert(bill(1))
        db.billItemDao().insertAll(listOf(item(billId, "Milk", "30", position = 0), item(billId, "Bread", "40", position = 1)))
        assertEquals(2, db.billItemDao().itemsForNow(billId).size)
        db.billDetailDao().deleteById(billId)
        assertEquals(0, db.billItemDao().itemsForNow(billId).size)
    }

    @Test
    fun searchMatchesNamesLiterallyWithEscapedWildcards() = runBlocking {
        val billId = db.billDetailDao().insert(bill(1))
        db.billItemDao().insertAll(
            listOf(
                item(billId, "Milk 2%", "30"),
                item(billId, "Milk 250", "40"),
            ),
        )
        val dao = db.billItemDao()
        val escaped = dao.search(escapeLike("2%"), "", null, null, 0, emptyList(), 0, 50, 0).first()
        assertEquals(listOf("Milk 2%"), escaped.map { it.item.itemName })
        val plain = dao.search("Milk", "", null, null, 0, emptyList(), 0, 50, 0).first()
        assertEquals(2, plain.size)
    }

    @Test
    fun searchFiltersByCategoryMerchantAndDate() = runBlocking {
        val old = db.billDetailDao().insert(bill(1, merchant = "DMART", date = Date(1_000_000)))
        val recent = db.billDetailDao().insert(bill(2, merchant = "UBER", date = Date(2_000_000)))
        db.billItemDao().insertAll(
            listOf(
                item(old, "Rice", "100", category = "Groceries"),
                item(recent, "Ride", "250", category = "Transport"),
            ),
        )
        val dao = db.billItemDao()

        val groceries = dao.search("", "", null, null, 1, listOf("Groceries"), 0, 50, 0).first()
        assertEquals(listOf("Rice"), groceries.map { it.item.itemName })

        val uber = dao.search("", "UBER", null, null, 0, emptyList(), 0, 50, 0).first()
        assertEquals(listOf("Ride"), uber.map { it.item.itemName })

        val dated = dao.search("", "", Date(1_500_000), null, 0, emptyList(), 0, 50, 0).first()
        assertEquals(listOf("Ride"), dated.map { it.item.itemName })
    }

    @Test
    fun analyticsRowsStayInsideTheDateRange() = runBlocking {
        val inside = db.billDetailDao().insert(bill(1, date = Date(1_500_000)))
        val outside = db.billDetailDao().insert(bill(2, date = Date(5_000_000)))
        db.billItemDao().insertAll(listOf(item(inside, "A", "10"), item(outside, "B", "20")))
        val rows = db.billItemDao().analyticsRows(Date(1_000_000), Date(2_000_000)).first()
        assertEquals(listOf("A"), rows.map { it.item.itemName })
    }

    @Test
    fun analyticsWithoutBoundsReturnsEverything() = runBlocking {
        val old = db.billDetailDao().insert(bill(1, date = Date(1_000_000)))
        val recent = db.billDetailDao().insert(bill(2, date = Date(5_000_000)))
        db.billItemDao().insertAll(listOf(item(old, "A", "10"), item(recent, "B", "20")))
        val rows = db.billItemDao().analyticsRows(null, null).first()
        assertEquals(listOf("B", "A"), rows.map { it.item.itemName })
    }

    @Test
    fun searchMerchantIsExactAndCombinesWithVerifiedAndDate() = runBlocking {
        val day = localDate(2026, Calendar.DECEMBER, 21)
        val nextDay = localDate(2026, Calendar.DECEMBER, 22)
        val verified = db.billDetailDao().insert(
            bill(1, merchant = "DMART", date = localDate(2026, Calendar.DECEMBER, 21, 18))
                .copy(verificationStatus = BillVerificationStatus.VERIFIED.name),
        )
        val unverified = db.billDetailDao().insert(
            bill(2, merchant = "DMART", date = localDate(2026, Calendar.DECEMBER, 21, 9)),
        )
        val similarName = db.billDetailDao().insert(
            bill(3, merchant = "DMART EXPRESS", date = localDate(2026, Calendar.DECEMBER, 21, 10))
                .copy(verificationStatus = BillVerificationStatus.VERIFIED.name),
        )
        val otherDay = db.billDetailDao().insert(
            bill(4, merchant = "DMART", date = localDate(2026, Calendar.DECEMBER, 20, 10))
                .copy(verificationStatus = BillVerificationStatus.VERIFIED.name),
        )
        db.billItemDao().insertAll(
            listOf(
                item(verified, "Wanted", "10"),
                item(unverified, "Unverified", "20"),
                item(similarName, "Similar merchant", "30"),
                item(otherDay, "Other day", "40"),
            ),
        )

        val rows = db.billItemDao()
            .search("", "DMART", day, nextDay, 0, emptyList(), 1, 50, 0)
            .first()

        assertEquals(listOf("Wanted"), rows.map { it.item.itemName })
    }

    @Test
    fun merchantsAndUsedCategoriesAreDistinctAndSorted() = runBlocking {
        val b1 = db.billDetailDao().insert(bill(1, merchant = "UBER"))
        val b2 = db.billDetailDao().insert(bill(2, merchant = "DMART"))
        db.billItemDao().insertAll(
            listOf(
                item(b1, "Ride", "250", category = "Transport"),
                item(b2, "Rice", "100", category = "Groceries"),
                item(b2, "Dal", "80", category = "Groceries"),
            ),
        )
        assertEquals(listOf("DMART", "UBER"), db.billItemDao().merchants().first())
        assertEquals(listOf("Groceries", "Transport"), db.billItemDao().usedCategories().first())
    }

    @Test
    fun reparentKeepsTheBillLinkedAfterAnExpenseEdit() = runBlocking {
        val dao = db.billDetailDao()
        val billId = dao.insert(bill(7))
        dao.reparent(oldUid = 7, newUid = 9, now = Date())
        assertEquals(9, dao.getById(billId)?.parentTransactionId)
        assertTrue(dao.getByParentNow(7) == null)
    }
}
