package com.danilkinkin.buckwheat.billbreakdown

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.billbreakdown.data.BillImageStore
import com.danilkinkin.buckwheat.billbreakdown.data.BillRepository
import com.danilkinkin.buckwheat.billbreakdown.data.BillSearchFilters
import com.danilkinkin.buckwheat.billbreakdown.data.BillVerificationStatus
import com.danilkinkin.buckwheat.billbreakdown.data.DateRange
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillDraft
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillItemDraft
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.DatabaseModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.math.BigDecimal
import java.util.Calendar
import java.util.Date

// BillRepository on the JVM: draft persistence, one-bill-per-parent guard, review flags
// and receipt file lifecycle. Bill items must never touch the parent transaction.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BillRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: DatabaseModule
    private lateinit var imageStore: BillImageStore
    private lateinit var repo: BillRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.cacheDir, "bills").deleteRecursively()
        File(context.filesDir, "bills").deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(context, DatabaseModule::class.java)
            .allowMainThreadQueries()
            .build()
        imageStore = BillImageStore(context)
        repo = BillRepository(db, db.billDetailDao(), db.billItemDao(), db.transactionDao(), imageStore)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun parent(type: TransactionType = TransactionType.SPENT): Transaction {
        val tx = Transaction(type = type, value = BigDecimal("10.00"), date = Date())
        tx.uid = db.transactionDao().insertConfirmed(tx).toInt()
        return tx
    }

    private fun draft(vararg names: String, total: String = "10.00") = BillDraft(
        merchantName = "DMART",
        billDate = Date(1_700_000_000_000),
        extractedTotal = BigDecimal(total),
        subtotal = null,
        taxTotal = null,
        discountTotal = null,
        items = names.map { name ->
            BillItemDraft(itemName = name, unitPrice = BigDecimal("5.00"), lineTotal = BigDecimal("5.00"))
        },
    )

    private fun stagedFile(): File {
        val dir = File(context.cacheDir, "bills").apply { mkdirs() }
        return File(dir, "staged-test").apply { writeBytes(byteArrayOf(1, 2, 3)) }
    }

    private fun localDate(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0): Date =
        Calendar.getInstance().apply {
            clear()
            set(year, month, day, hour, minute, 0)
        }.time

    @Test
    fun saveDraftPersistsBillItemsAndImage() = runBlocking {
        val tx = parent()
        val staged = stagedFile()
        val result = repo.saveDraft(tx.uid, draft("Milk", "Bread"), staged, verified = true)

        val billId = result.getOrThrow()
        val bill = repo.billFor(tx.uid).first()!!
        assertEquals(listOf("Milk", "Bread"), bill.items.map { it.itemName })
        assertEquals(BillVerificationStatus.VERIFIED.name, bill.detail.verificationStatus)
        assertNotNull(bill.detail.receiptImagePath)
        assertTrue(imageStore.exists(bill.detail.receiptImagePath!!))
        assertFalse(staged.exists())

        assertEquals(billId, bill.detail.id)
        // The parent expense is untouched by bill persistence.
        assertEquals(BigDecimal("10.00"), db.transactionDao().getById(tx.uid)!!.value)
    }

    @Test
    fun saveDraftRejectsSecondBillForParent() = runBlocking {
        val tx = parent()
        assertTrue(repo.saveDraft(tx.uid, draft("Milk"), null, verified = false).isSuccess)
        val second = repo.saveDraft(tx.uid, draft("Tea"), null, verified = false)
        assertTrue(second.isFailure)
    }

    @Test
    fun saveDraftRejectsNonSpentParent() = runBlocking {
        val income = parent(TransactionType.INCOME)
        assertTrue(repo.saveDraft(income.uid, draft("Milk"), null, verified = false).isFailure)
    }

    @Test
    fun saveDraftRejectsInvalidItemAndWritesNothing() = runBlocking {
        val tx = parent()
        val bad = BillDraft(
            merchantName = null,
            billDate = Date(),
            extractedTotal = null,
            subtotal = null,
            taxTotal = null,
            discountTotal = null,
            items = listOf(
                BillItemDraft(
                    itemName = "Milk",
                    quantity = BigDecimal.ZERO,
                    unitPrice = BigDecimal("5.00"),
                    lineTotal = BigDecimal("5.00"),
                ),
            ),
        )
        assertTrue(repo.saveDraft(tx.uid, bad, null, verified = false).isFailure)
        assertEquals(null, db.billDetailDao().getByParentNow(tx.uid))
    }

    @Test
    fun editingItemsMarksVerifiedBillForReview() = runBlocking {
        val tx = parent()
        repo.saveDraft(tx.uid, draft("Milk"), null, verified = true).getOrThrow()
        val bill = repo.billFor(tx.uid).first()!!
        assertEquals(BillVerificationStatus.VERIFIED.name, bill.detail.verificationStatus)

        repo.updateItem(bill.items.first().id, BillItemDraft(itemName = "Milk 1L", unitPrice = BigDecimal("5.50"), lineTotal = BigDecimal("5.50"))).getOrThrow()

        val updated = repo.billFor(tx.uid).first()!!
        assertEquals(BillVerificationStatus.NEEDS_REVIEW.name, updated.detail.verificationStatus)
        assertTrue(updated.items.first().isEdited)
        assertEquals("Milk 1L", updated.items.first().itemName)
    }

    @Test
    fun deleteBillRemovesRowsAndImage() = runBlocking {
        val tx = parent()
        val staged = stagedFile()
        val billId = repo.saveDraft(tx.uid, draft("Milk"), staged, verified = false).getOrThrow()
        val path = db.billDetailDao().getById(billId)!!.receiptImagePath!!

        repo.deleteBill(billId).getOrThrow()

        assertEquals(null, repo.billFor(tx.uid).first())
        assertFalse(imageStore.exists(path))
    }

    @Test
    fun pruneOrphanReceiptsDeletesOnlyOldUnknownFiles() = runBlocking {
        val tx = parent()
        repo.saveDraft(tx.uid, draft("Milk"), stagedFile(), verified = false).getOrThrow()
        val oldOrphan = File(context.filesDir, "bills/orphan.jpg").apply { parentFile?.mkdirs(); writeBytes(byteArrayOf(9)) }
        oldOrphan.setLastModified(System.currentTimeMillis() - 25 * 60 * 60 * 1000L)
        // A just-written file may still be waiting for its bill row - it must survive.
        val freshOrphan = File(context.filesDir, "bills/fresh.jpg").apply { parentFile?.mkdirs(); writeBytes(byteArrayOf(7)) }

        repo.pruneOrphanReceipts()

        assertFalse(oldOrphan.exists())
        assertTrue(freshOrphan.exists())
        assertEquals(1, db.billDetailDao().allReceiptPaths().size)
    }

    @Test
    fun searchTreatsAPickedDateAsTheWholeDay() = runBlocking {
        val tx = parent()
        val day = localDate(2026, Calendar.DECEMBER, 21)
        repo.saveDraft(
            tx.uid,
            draft("Milk").copy(billDate = localDate(2026, Calendar.DECEMBER, 21, 18, 30)),
            null,
            verified = false,
        ).getOrThrow()

        val rows = repo.search(BillSearchFilters(start = day, end = day)).first()

        assertEquals(listOf("Milk"), rows.map { it.item.itemName })
    }

    @Test
    fun searchOrdersAnInvertedRangeInsteadOfReturningNothing() = runBlocking {
        val tx = parent()
        repo.saveDraft(
            tx.uid,
            draft("Milk").copy(billDate = localDate(2026, Calendar.DECEMBER, 21, 18)),
            null,
            verified = false,
        ).getOrThrow()

        val rows = repo.search(
            BillSearchFilters(
                start = localDate(2026, Calendar.DECEMBER, 22),
                end = localDate(2026, Calendar.DECEMBER, 20),
            ),
        ).first()

        assertEquals(listOf("Milk"), rows.map { it.item.itemName })
    }

    @Test
    fun analyticsTreatsAPickedDateAsTheWholeDay() = runBlocking {
        val tx = parent()
        val day = localDate(2026, Calendar.DECEMBER, 21)
        repo.saveDraft(
            tx.uid,
            draft("Milk").copy(billDate = localDate(2026, Calendar.DECEMBER, 21, 18)),
            null,
            verified = false,
        ).getOrThrow()

        val rows = repo.analytics(DateRange(start = day, end = day)).first()

        assertEquals(listOf("Milk"), rows.map { it.item.itemName })
    }

    @Test
    fun analyticsWithoutARangeCoversAllTime() = runBlocking {
        val tx = parent()
        repo.saveDraft(
            tx.uid,
            draft("Milk").copy(billDate = localDate(2020, Calendar.JANUARY, 2, 9)),
            null,
            verified = false,
        ).getOrThrow()

        val rows = repo.analytics(DateRange()).first()

        assertEquals(listOf("Milk"), rows.map { it.item.itemName })
    }
}
