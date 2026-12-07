package com.danilkinkin.buckwheat.statementimport

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.di.SpendsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class StatementImportState(
    val rows: List<ParsedStatementRow>,
    val skipped: Int,
)

// Holds the parsed statement between the file picker (Settings) and the preview sheet,
// and runs the confirmed import through the same SpendsRepository.importTransactions
// path as every other import (exact + day-level dedupe, merchant learning, archiving).
@HiltViewModel
class StatementImportViewModel @Inject constructor(
    private val spendsRepository: SpendsRepository,
) : ViewModel() {

    val accounts: StateFlow<List<Account>> = spendsRepository.getAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val state = MutableStateFlow<StatementImportState?>(null)
    val selectedAccountId = MutableStateFlow<Long?>(null)

    fun load(result: StatementParseResult) {
        state.value = StatementImportState(rows = result.rows, skipped = result.skipped)
        selectedAccountId.value = null
    }

    fun selectAccount(accountId: Long) {
        selectedAccountId.value = accountId
    }

    fun clear() {
        state.value = null
        selectedAccountId.value = null
    }

    // Effective account for the import: explicit selection, else the first (default)
    // account. Null only when no account exists yet, matching legacy transaction rows.
    fun effectiveAccountId(): Long? =
        selectedAccountId.value ?: accounts.value.firstOrNull()?.id

    suspend fun confirm(): Int {
        val current = state.value ?: return 0
        val accountId = effectiveAccountId()
        val transactions = current.rows.map { row ->
            Transaction(
                type = row.type,
                value = row.amount,
                date = row.date,
                comment = row.comment,
                accountId = accountId,
            )
        }
        spendsRepository.importTransactions(transactions)
        clear()
        return transactions.size
    }
}
