package com.danilkinkin.buckwheat.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.data.dao.CaptureRejectionDao
import com.danilkinkin.buckwheat.data.dao.PendingCaptureDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.CaptureRejection
import com.danilkinkin.buckwheat.data.entities.CaptureStatus
import com.danilkinkin.buckwheat.data.entities.PendingCapture
import android.util.Log
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.di.SpendsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.Date
import javax.inject.Inject

const val PENDING_CAPTURES_SHEET = "pending_captures"

private const val MATCH_WINDOW_MS = 48L * 60L * 60L * 1000L

@HiltViewModel
class PendingCapturesViewModel @Inject constructor(
    private val pendingCaptureDao: PendingCaptureDao,
    private val captureRejectionDao: CaptureRejectionDao,
    private val transactionDao: TransactionDao,
    private val spendsRepository: SpendsRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    /**
     * Every retained row, resolved tombstones included: the pending sheet filters it and
     * the capture log lists the resolved ones.
     */
    val captures: StateFlow<List<PendingCapture>> = pendingCaptureDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Open captures only - badge and History banner count these. */
    val count: StateFlow<Int> = pendingCaptureDao.getOpenCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val needsReviewCount: StateFlow<Int> =
        pendingCaptureDao.getCountByStatus(CaptureStatus.NEEDS_REVIEW)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Metadata-only rejection inbox rows (package, reason, time; never text). */
    val rejections: StateFlow<List<CaptureRejection>> = captureRejectionDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val accounts: StateFlow<List<Account>> = spendsRepository.getAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        pruneByRetention()
    }

    /**
     * Prunes terminal captures and rejection rows older than [retentionDays], or the
     * stored retention setting when null. Open captures are never pruned: they stay until
     * the user resolves them.
     */
    fun pruneByRetention(retentionDays: Int? = null) {
        viewModelScope.launch {
            val days = retentionDays ?: settingsRepository.getCaptureRetentionDays().first()
            CaptureRetention.prune(
                pendingCaptureDao = pendingCaptureDao,
                captureRejectionDao = captureRejectionDao,
                nowEpochMillis = System.currentTimeMillis(),
                retentionDays = days,
            )
        }
    }

    // Guards double-tap confirm: add-then-resolve spans two suspend points, so a second
    // tap would insert a duplicate transaction before the first resolves the capture.
    private val confirmingIds = mutableSetOf<Int>()

    fun confirm(
        capture: PendingCapture,
        amount: BigDecimal,
        merchant: String,
        accountId: Long? = capture.accountId,
        category: String? = null,
    ) {
        if (amount <= BigDecimal.ZERO) return
        if (!confirmingIds.add(capture.id)) return
        viewModelScope.launch {
          var inserted: Transaction? = null
          try {
            val transaction = Transaction(
                type = capture.type,
                value = amount,
                date = capture.detectedAt,
                comment = merchant.trim(),
                category = if (capture.type == TransactionType.SPENT) category else null,
                accountId = accountId,
            )
            when (capture.type) {
                // addSpent writes the budget counters and stamps the row uid on success.
                TransactionType.SPENT -> {
                    val result = spendsRepository.addSpent(transaction)
                    if (result.blocked) {
                        // A BLOCK rule refused the save: keep the capture open, but
                        // surface it under "Needs review" instead of silently dropping it.
                        pendingCaptureDao.updateStatus(capture.id, CaptureStatus.NEEDS_REVIEW)
                    } else if (transaction.uid != 0) {
                        inserted = transaction
                        pendingCaptureDao.markConfirmed(capture.id, transaction.uid, Date())
                        // An explicitly picked category is a user correction: lock the
                        // row, remember the merchant and backfill its unlocked rows.
                        if (category != null) {
                            spendsRepository.setSpentCategory(transaction, category)
                        }
                    }
                }

                else -> {
                    val uid = transactionDao.insertConfirmed(transaction).toInt()
                    transaction.uid = uid
                    inserted = transaction
                    pendingCaptureDao.markConfirmed(capture.id, uid, Date())
                }
            }
          } catch (e: Exception) {
            // The spend may have landed before the capture bookkeeping failed: undo it
            // (budget counters included) so a retry cannot import it twice.
            inserted?.let { runCatching { spendsRepository.removeSpent(it) } }
            runCatching { pendingCaptureDao.updateStatus(capture.id, CaptureStatus.NEEDS_REVIEW) }
            Log.e("PendingCapturesViewModel", "Confirm failed for capture ${capture.id}", e)
          } finally {
            confirmingIds.remove(capture.id)
          }
        }
    }

    /** Discard keeps a tombstone so a re-posted alert cannot resurface; retention prunes it. */
    fun discard(capture: PendingCapture) {
        viewModelScope.launch {
            pendingCaptureDao.markDismissed(capture.id, Date())
        }
    }

    /**
     * Best transaction to offer in the merge panel. Prefers the row already linked at
     * ingest time, otherwise re-scores recent transactions with the shared matcher.
     */
    suspend fun findMergeCandidate(capture: PendingCapture): CaptureMergeCandidate? {
        capture.linkedTransactionId?.let { uid ->
            transactionDao.getById(uid)?.let { transaction ->
                return CaptureMergeCandidate(transaction, capture.mergeScore ?: 1.0)
            }
        }
        val transactions = transactionDao.getAllNowInRange(
            capture.detectedAt.time - MATCH_WINDOW_MS,
            capture.detectedAt.time + MATCH_WINDOW_MS,
        )
        if (transactions.isEmpty()) return null
        val accountsById = spendsRepository.getAllAccounts().first().associateBy { it.id }
        return CaptureReviewUi.bestCandidate(capture, transactions, accountsById)
    }

    /**
     * Merge the capture into an existing transaction: only blank fields are filled, then
     * the capture is tombstoned as MERGED with the link kept for provenance.
     */
    fun merge(
        capture: PendingCapture,
        transaction: Transaction,
        category: String? = null,
        accountId: Long? = capture.accountId,
    ) {
        viewModelScope.launch {
            val merged = CaptureReviewUi.mergeFields(transaction, capture, category, accountId)
            if (merged != transaction) transactionDao.update(merged)
            pendingCaptureDao.markMerged(capture.id, transaction.uid, capture.mergeScore, Date())
        }
    }

    // --- capture log actions ---

    fun dismissRejection(rejection: CaptureRejection) {
        viewModelScope.launch {
            captureRejectionDao.markResolved(rejection.id, Date())
        }
    }

    fun deleteRejection(rejection: CaptureRejection) {
        viewModelScope.launch {
            captureRejectionDao.deleteById(rejection.id)
        }
    }

    /** Explicit user clear of a resolved tombstone from the log. */
    fun deleteCapture(capture: PendingCapture) {
        viewModelScope.launch {
            pendingCaptureDao.deleteById(capture.id)
        }
    }
}
