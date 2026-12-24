package com.danilkinkin.buckwheat.capture

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.data.dao.PendingCaptureDao
import com.danilkinkin.buckwheat.data.entities.CaptureStatus
import com.danilkinkin.buckwheat.data.entities.PendingCapture
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.FakeAccountDao
import com.danilkinkin.buckwheat.di.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.util.Date
import java.util.Locale

/** In-memory PendingCaptureDao replicating the Room query semantics used by the ingestor. */
private class FakePendingCaptureDao : PendingCaptureDao {
    val stored = mutableListOf<PendingCapture>()
    private val flow = MutableStateFlow<List<PendingCapture>>(emptyList())
    private var nextId = 1

    override fun getAll(): Flow<List<PendingCapture>> = flow

    override fun getCount(): Flow<Int> = flow.map { it.size }

    override suspend fun insert(capture: PendingCapture): Long {
        if (stored.any { it.dedupKey == capture.dedupKey }) return -1L
        capture.id = nextId++
        stored += capture
        flow.value = stored.toList()
        return capture.id.toLong()
    }

    override suspend fun countRecentSameAmountMerchant(
        packageName: String,
        type: TransactionType,
        amount: BigDecimal,
        merchantLower: String,
        fromEpochMillis: Long,
        toEpochMillis: Long,
    ): Int = stored.count { capture ->
        capture.packageName == packageName &&
            capture.type == type &&
            capture.amount.compareTo(amount) == 0 &&
            capture.merchant.trim().lowercase(Locale.ROOT) == merchantLower &&
            capture.detectedAt.time in fromEpochMillis..toEpochMillis
    }

    override suspend fun deleteById(id: Int) {
        stored.removeAll { it.id == id }
        flow.value = stored.toList()
    }

    override suspend fun deleteDetectedBefore(beforeEpochMillis: Long) {
        stored.removeAll { it.detectedAt.time < beforeEpochMillis }
        flow.value = stored.toList()
    }

    override suspend fun deleteAll() {
        stored.clear()
        flow.value = emptyList()
    }

    // New F2/F3/F15 DAO surface: not exercised by this ingestor test. The dedicated
    // PendingCaptureDao Room test covers these; this fake only keeps the interface
    // compiling for the ingestor tests above.
    override suspend fun getById(id: Int): PendingCapture? = TODO("not used by CaptureIngestorTest")

    override suspend fun findByDedupKey(dedupKey: String): PendingCapture? =
        stored.firstOrNull { it.dedupKey == dedupKey }

    override suspend fun getOpenInWindow(
        fromEpochMillis: Long,
        toEpochMillis: Long,
    ): List<PendingCapture> = TODO("not used by CaptureIngestorTest")

    override suspend fun findRecentByReference(
        reference: String,
        type: TransactionType,
        amount: BigDecimal,
        fromEpochMillis: Long,
        toEpochMillis: Long,
    ): PendingCapture? = TODO("not used by CaptureIngestorTest")

    override fun getAllOpen(): Flow<List<PendingCapture>> = TODO("not used by CaptureIngestorTest")

    override fun getOpenCount(): Flow<Int> = TODO("not used by CaptureIngestorTest")

    override fun getByStatus(status: CaptureStatus): Flow<List<PendingCapture>> =
        TODO("not used by CaptureIngestorTest")

    override fun getCountByStatus(status: CaptureStatus): Flow<Int> =
        TODO("not used by CaptureIngestorTest")

    override suspend fun updateStatus(id: Int, status: CaptureStatus): Int =
        TODO("not used by CaptureIngestorTest")

    override suspend fun resolve(id: Int, status: CaptureStatus, resolvedAt: Date): Int =
        TODO("not used by CaptureIngestorTest")

    override suspend fun markConfirmed(id: Int, transactionId: Int, resolvedAt: Date): Int =
        TODO("not used by CaptureIngestorTest")

    override suspend fun markDismissed(id: Int, resolvedAt: Date): Int =
        TODO("not used by CaptureIngestorTest")

    override suspend fun markDuplicate(
        id: Int,
        transactionId: Int?,
        mergeScore: Double?,
        resolvedAt: Date,
    ): Int = TODO("not used by CaptureIngestorTest")

    override suspend fun markMerged(
        id: Int,
        transactionId: Int,
        mergeScore: Double?,
        resolvedAt: Date,
    ): Int = TODO("not used by CaptureIngestorTest")

    override suspend fun updateMergeScore(id: Int, mergeScore: Double?): Int =
        TODO("not used by CaptureIngestorTest")

    override suspend fun incrementRepostCount(id: Int): Int = TODO("not used by CaptureIngestorTest")

    override suspend fun enrich(
        id: Int,
        merchant: String,
        accountId: Long?,
        currencyCode: String?,
        reference: String?,
    ): Int = TODO("not used by CaptureIngestorTest")

    override suspend fun deleteResolvedBefore(beforeEpochMillis: Long): Int =
        TODO("not used by CaptureIngestorTest")

    override suspend fun deleteByStatusBefore(status: CaptureStatus, beforeEpochMillis: Long): Int =
        TODO("not used by CaptureIngestorTest")
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CaptureIngestorTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settingsRepository = SettingsRepository(context)
    private val pendingCaptureDao = FakePendingCaptureDao()
    private val ingestor = CaptureIngestor(pendingCaptureDao, FakeAccountDao(), settingsRepository)

    private val t0 = 1_700_000_000_000L
    private val debitText = "Rs.1,234.00 debited from a/c xx1234 at AMAZON on 05 Jan. Available balance Rs.10,000.00"

    @Before
    fun enableCapture() = runTest {
        settingsRepository.switchNotificationAutoCaptureEnabled(true)
        settingsRepository.switchMultiAccountEnabled(false)
    }

    private suspend fun ingest(text: String = debitText, pkg: String = "com.axis.bank", at: Long = t0) =
        ingestor.ingest(context, pkg, "Axis Bank", text, at)

    @Test
    fun toggleOffStoresNothing() = runTest {
        settingsRepository.switchNotificationAutoCaptureEnabled(false)
        assertFalse(ingest())
        assertTrue(pendingCaptureDao.stored.isEmpty())
    }

    @Test
    fun unparseableStoresNothing() = runTest {
        assertFalse(ingest(text = "Your OTP is 123456. Do not share."))
        assertTrue(pendingCaptureDao.stored.isEmpty())
    }

    @Test
    fun firstAlertStored() = runTest {
        assertTrue(ingest())
        assertEquals(1, pendingCaptureDao.stored.size)
    }

    @Test
    fun sameAlertWithinTwoMinutesSkipped() = runTest {
        assertTrue(ingest())
        assertFalse(ingest(at = t0 + 60_000)) // same amount/type/merchant, +1 min
        assertEquals(1, pendingCaptureDao.stored.size)
    }

    @Test
    fun sameAlertAfterWindowStored() = runTest {
        assertTrue(ingest())
        assertTrue(ingest(at = t0 + 5 * 60_000)) // outside ±2 min window
        assertEquals(2, pendingCaptureDao.stored.size)
    }

    @Test
    fun differentMerchantWithinWindowStored() = runTest {
        assertTrue(ingest())
        assertTrue(
            ingest(
                text = "Rs.1,234.00 debited from a/c xx1234 at FLIPKART on 05 Jan. Available balance Rs.10,000.00",
                at = t0 + 60_000,
            ),
        )
        assertEquals(2, pendingCaptureDao.stored.size)
    }

    @Test
    fun differentAmountWithinWindowStored() = runTest {
        assertTrue(ingest())
        assertTrue(
            ingest(
                text = "Rs.999.00 debited from a/c xx1234 at AMAZON on 05 Jan. Available balance Rs.10,000.00",
                at = t0 + 60_000,
            ),
        )
        assertEquals(2, pendingCaptureDao.stored.size)
    }
}
