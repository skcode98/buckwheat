package com.danilkinkin.buckwheat.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.data.dao.PendingCaptureDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.PendingCapture
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.SpendsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

const val PENDING_CAPTURES_SHEET = "pending_captures"

private const val PENDING_RETENTION_MS = 30L * 24 * 60 * 60 * 1000

@HiltViewModel
class PendingCapturesViewModel @Inject constructor(
    private val pendingCaptureDao: PendingCaptureDao,
    private val transactionDao: TransactionDao,
    private val spendsRepository: SpendsRepository,
) : ViewModel() {

    val captures: StateFlow<List<PendingCapture>> = pendingCaptureDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val count: StateFlow<Int> = pendingCaptureDao.getCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val accounts: StateFlow<List<Account>> = spendsRepository.getAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            pendingCaptureDao.deleteDetectedBefore(System.currentTimeMillis() - PENDING_RETENTION_MS)
        }
    }

    // Guards double-tap confirm: add-then-delete spans two suspend points, so a second
    // tap would insert a duplicate transaction before the first deletes the capture.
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
                TransactionType.SPENT -> spendsRepository.addSpent(transaction)
                else -> transactionDao.insert(transaction)
            }
            pendingCaptureDao.deleteById(capture.id)
          } finally {
            confirmingIds.remove(capture.id)
          }
        }
    }

    fun discard(capture: PendingCapture) {
        viewModelScope.launch {
            pendingCaptureDao.deleteById(capture.id)
        }
    }
}
