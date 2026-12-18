package com.danilkinkin.buckwheat.billbreakdown

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.billbreakdown.data.BillImageStore
import com.danilkinkin.buckwheat.billbreakdown.data.BillRepository
import com.danilkinkin.buckwheat.billbreakdown.data.PendingBillDraft
import com.danilkinkin.buckwheat.billbreakdown.data.PendingBillDraftStore
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillDraft
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillItemDraft
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.DatabaseModule
import com.danilkinkin.buckwheat.di.inMemoryDatabase
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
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

// Covers the in-memory handoff between the bill sheet and the expense save:
// the store survives a failed save and is cleared after a successful attach.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PendingBillAttachTest {

    private lateinit var db: DatabaseModule
    private lateinit var repository: BillRepository
    private lateinit var store: PendingBillDraftStore

    private val draft = BillDraft(
        merchantName = "Corner Shop",
        billDate = Date(),
        extractedTotal = BigDecimal("50"),
        subtotal = null,
        taxTotal = null,
        discountTotal = null,
        items = listOf(
            BillItemDraft(
                itemName = "Coffee",
                unitPrice = BigDecimal("50"),
                lineTotal = BigDecimal("50"),
            ),
        ),
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        db = inMemoryDatabase(context)
        repository = BillRepository(
            db,
            db.billDetailDao(),
            db.billItemDao(),
            db.transactionDao(),
            BillImageStore(context),
        )
        store = PendingBillDraftStore()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun storeKeepsDraftUntilCleared() {
        store.set(PendingBillDraft(draft, stagedImage = null, verified = false))
        assertNotNull(store.peek())
        store.clear()
        assertNull(store.peek())
    }

    @Test
    fun successfulSaveAttachesBillToTheInsertedExpenseAndClearsStore() = runBlocking {
        val uid = db.transactionDao().insertConfirmed(
            Transaction(type = TransactionType.SPENT, value = BigDecimal("50"), date = Date()),
        ).toInt()
        store.set(PendingBillDraft(draft, stagedImage = null, verified = false))

        // Same sequence as SpendsViewModel.addSpent after the insert.
        val pending = store.peek()!!
        val saved = repository.saveDraft(uid, pending.draft, pending.stagedImage, pending.verified)
        if (saved.isSuccess) store.clear()

        assertTrue(saved.isSuccess)
        assertNull(store.peek())
        val bill = repository.billFor(uid).firstOrNull()
        assertNotNull(bill)
        assertEquals(1, bill!!.items.size)
        assertEquals(uid, bill.detail.parentTransactionId)
    }

    @Test
    fun failedSaveKeepsThePendingDraft() = runBlocking {
        val incomeUid = db.transactionDao().insertConfirmed(
            Transaction(type = TransactionType.INCOME, value = BigDecimal("50"), date = Date()),
        ).toInt()
        store.set(PendingBillDraft(draft, stagedImage = null, verified = false))

        val pending = store.peek()!!
        val saved = repository.saveDraft(incomeUid, pending.draft, pending.stagedImage, pending.verified)
        if (saved.isSuccess) store.clear()

        assertTrue(saved.isFailure)
        assertNotNull(store.peek())
        assertNull(repository.billFor(incomeUid).firstOrNull())
    }
}
