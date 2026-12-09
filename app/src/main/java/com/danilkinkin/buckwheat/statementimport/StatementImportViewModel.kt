package com.danilkinkin.buckwheat.statementimport

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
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
    // Raw CSV/XLSX table retained so the Advanced mapping can re-parse instantly.
    // Null for PDF imports (OCR lines have no columns to map).
    val sourceTable: List<List<String>>? = null,
    val currentMapping: ColumnMapping? = null,
    val isPdf: Boolean = false,
)

// Holds the parsed statement between the file picker (Settings) and the preview sheet,
// and runs the confirmed import through SpendsRepository.importTransactions in
// statement mode (count-based dedupe). The preview supports excluding individual rows
// (e.g. person-to-person sends), a spends-only bulk filter, and manual column mapping
// for CSV/XLSX files whose headers auto-detection got wrong.
@HiltViewModel
class StatementImportViewModel @Inject constructor(
    private val spendsRepository: SpendsRepository,
) : ViewModel() {

    val accounts: StateFlow<List<Account>> = spendsRepository.getAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val state = MutableStateFlow<StatementImportState?>(null)
    val selectedAccountId = MutableStateFlow<Long?>(null)

    // Row indexes (into state.rows) the user excluded in the preview.
    val excludedIndexes = MutableStateFlow<Set<Int>>(emptySet())
    val spendsOnly = MutableStateFlow(false)

    // Income indexes excluded by the spends-only switch (vs manually unticked), so
    // turning the switch off restores exactly those rows.
    private var autoExcludedIncomeIndexes: Set<Int> = emptySet()

    fun load(
        result: StatementParseResult,
        sourceTable: List<List<String>>? = null,
        detectedMapping: ColumnMapping? = null,
        isPdf: Boolean = false,
    ) {
        state.value = StatementImportState(
            rows = result.rows,
            skipped = result.skipped,
            sourceTable = sourceTable,
            currentMapping = detectedMapping,
            isPdf = isPdf,
        )
        selectedAccountId.value = null
        excludedIndexes.value = emptySet()
        spendsOnly.value = false
        autoExcludedIncomeIndexes = emptySet()
    }

    fun selectAccount(accountId: Long) {
        selectedAccountId.value = accountId
    }

    fun clear() {
        state.value = null
        selectedAccountId.value = null
        excludedIndexes.value = emptySet()
        spendsOnly.value = false
        autoExcludedIncomeIndexes = emptySet()
    }

    fun toggleRow(index: Int) {
        excludedIndexes.value = if (index in excludedIndexes.value) {
            autoExcludedIncomeIndexes -= index
            excludedIndexes.value - index
        } else {
            excludedIndexes.value + index
        }
    }

    fun setSpendsOnly(enabled: Boolean) {
        spendsOnly.value = enabled
        val current = state.value ?: return
        if (enabled) {
            val incomeIndexes = current.rows.indices
                .filter { current.rows[it].type == TransactionType.INCOME }
                .toSet()
            autoExcludedIncomeIndexes = incomeIndexes - excludedIndexes.value
            excludedIndexes.value = excludedIndexes.value + incomeIndexes
        } else {
            excludedIndexes.value = excludedIndexes.value - autoExcludedIncomeIndexes
            autoExcludedIncomeIndexes = emptySet()
        }
    }

    // Re-parse the retained source table with a user-chosen mapping (Advanced UI).
    fun applyMapping(mapping: ColumnMapping) {
        val current = state.value ?: return
        val table = current.sourceTable ?: return
        val result = StatementParser.parseTable(table, mapping)
        state.value = current.copy(
            rows = result.rows,
            skipped = result.skipped,
            currentMapping = mapping,
        )
        excludedIndexes.value = emptySet()
        spendsOnly.value = false
        autoExcludedIncomeIndexes = emptySet()
    }

    fun selectedRows(): List<ParsedStatementRow> {
        val current = state.value ?: return emptyList()
        return current.rows.filterIndexed { index, _ -> index !in excludedIndexes.value }
    }

    // Effective account for the import: explicit selection, else the pinned default
    // (single resolver shared with balances/editor). Null only when no account exists.
    fun effectiveAccountId(): Long? =
        selectedAccountId.value
            ?: com.danilkinkin.buckwheat.accounts.AccountBalances.defaultAccountId(accounts.value)

    suspend fun confirm(): Int {
        val rows = selectedRows()
        if (rows.isEmpty()) return 0
        val accountId = effectiveAccountId()
        val transactions = rows.map { row ->
            Transaction(
                type = row.type,
                value = row.amount,
                date = row.date,
                comment = row.comment,
                accountId = accountId,
            )
        }
        val inserted = spendsRepository.importTransactions(transactions, statementMode = true)
        clear()
        return inserted
    }
}
