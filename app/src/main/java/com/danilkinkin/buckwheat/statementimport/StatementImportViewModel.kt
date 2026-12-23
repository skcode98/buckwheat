package com.danilkinkin.buckwheat.statementimport

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.toTransactionType
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.parser.ColumnMapping
import com.danilkinkin.buckwheat.parser.MoneyDirection
import com.danilkinkin.buckwheat.parser.ParsedStatementRow
import com.danilkinkin.buckwheat.parser.StatementParseResult
import com.danilkinkin.buckwheat.parser.StatementParser
import com.danilkinkin.buckwheat.util.DAY
import com.danilkinkin.buckwheat.util.roundToDay
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import java.math.BigDecimal
import java.util.Date
import javax.inject.Inject

// Opt-in statement anchor resolved from the checkbox, the parsed closing balance and the
// effective account. Null means "save nothing". Top-level and pure so it is unit-testable
// without the ViewModel's repository.
internal data class ClosingBalanceAnchor(val accountId: Long, val balance: BigDecimal)

internal fun closingBalanceAnchor(
    optIn: Boolean,
    closingBalance: BigDecimal?,
    accountId: Long?,
): ClosingBalanceAnchor? =
    if (optIn && closingBalance != null && accountId != null) {
        ClosingBalanceAnchor(accountId = accountId, balance = closingBalance)
    } else {
        null
    }

data class StatementImportState(
    val rows: List<ParsedStatementRow>,
    val skipped: Int,
    // Raw CSV/XLSX table retained so the Advanced mapping can re-parse instantly.
    // Null for PDF imports (OCR lines have no columns to map).
    val sourceTable: List<List<String>>? = null,
    val currentMapping: ColumnMapping? = null,
    val isPdf: Boolean = false,
    // Multi-sheet XLSX: per-sheet tables (+1904 flags) so Advanced re-parse loops sheets
    // instead of one concatenated table. Null for CSV/PDF/single-sheet imports.
    val sheetTables: List<List<List<String>>>? = null,
    val sheetDate1904: List<Boolean>? = null,
    // Bank-reported closing balance of the statement, when the file carries one.
    // Optional anchor source: never saved unless the user opts in.
    val closingBalance: BigDecimal? = null,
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

    // Opt-in: save the statement's closing balance as a BalanceSnapshot anchor after
    // the import commits. Default off - an anchor supersedes older history.
    val saveClosingBalance = MutableStateFlow(false)

    fun setSaveClosingBalance(enabled: Boolean) {
        saveClosingBalance.value = enabled
    }

    fun load(
        result: StatementParseResult,
        sourceTable: List<List<String>>? = null,
        detectedMapping: ColumnMapping? = null,
        isPdf: Boolean = false,
        sheetTables: List<List<List<String>>>? = null,
        sheetDate1904: List<Boolean>? = null,
    ) {
        state.value = StatementImportState(
            rows = result.rows,
            skipped = result.skipped,
            sourceTable = sourceTable,
            currentMapping = detectedMapping,
            isPdf = isPdf,
            sheetTables = sheetTables,
            sheetDate1904 = sheetDate1904,
            closingBalance = result.closingBalance,
        )
        selectedAccountId.value = null
        excludedIndexes.value = emptySet()
        spendsOnly.value = false
        autoExcludedIncomeIndexes = emptySet()
        saveClosingBalance.value = false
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
        saveClosingBalance.value = false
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
                .filter { current.rows[it].type == MoneyDirection.INCOME }
                .toSet()
            autoExcludedIncomeIndexes = incomeIndexes - excludedIndexes.value
            excludedIndexes.value = excludedIndexes.value + incomeIndexes
        } else {
            excludedIndexes.value = excludedIndexes.value - autoExcludedIncomeIndexes
            autoExcludedIncomeIndexes = emptySet()
        }
    }

    // Re-parse with a user-chosen mapping (Advanced UI). Multi-sheet XLSX loops
    // per-sheet tables: the chosen mapping applies where it fits that sheet,
    // other sheets keep their auto-detected mapping.
    fun applyMapping(mapping: ColumnMapping) {
        val current = state.value ?: return
        val sheets = current.sheetTables
        if (sheets != null) {
            val (result, firstMapping) = parseSheets(current, sheets) { sheet ->
                if (mapping.isUsable && mapping.headerRowIndex in sheet.indices) mapping
                else StatementParser.detectColumns(sheet)
            }
            state.value = current.copy(
                rows = result.rows,
                skipped = result.skipped,
                currentMapping = firstMapping ?: mapping,
                closingBalance = result.closingBalance,
            )
        } else {
            val table = current.sourceTable ?: return
            val result = StatementParser.parseTable(table, mapping, current.sheetDate1904?.firstOrNull() ?: false)
            state.value = current.copy(
                rows = result.rows,
                skipped = result.skipped,
                currentMapping = mapping,
                closingBalance = result.closingBalance,
            )
        }
        excludedIndexes.value = emptySet()
        spendsOnly.value = false
        autoExcludedIncomeIndexes = emptySet()
    }

    // Pick a different header row, then auto-map columns from it (per sheet for XLSX).
    fun setHeaderRow(headerRowIndex: Int) {
        val current = state.value ?: return
        val sheets = current.sheetTables
        if (sheets != null) {
            val (result, firstMapping) = parseSheets(current, sheets) { sheet ->
                val mapped = StatementParser.mappingForHeaderRow(sheet, headerRowIndex)
                if (mapped.isUsable) mapped else StatementParser.detectColumns(sheet)
            }
            state.value = current.copy(
                rows = result.rows,
                skipped = result.skipped,
                currentMapping = firstMapping,
                closingBalance = result.closingBalance,
            )
        } else {
            val table = current.sourceTable ?: return
            val mapping = StatementParser.mappingForHeaderRow(table, headerRowIndex)
            val result = StatementParser.parseTable(table, mapping, current.sheetDate1904?.firstOrNull() ?: false)
            state.value = current.copy(
                rows = result.rows,
                skipped = result.skipped,
                currentMapping = mapping,
                closingBalance = result.closingBalance,
            )
        }
        excludedIndexes.value = emptySet()
        spendsOnly.value = false
        autoExcludedIncomeIndexes = emptySet()
    }

    private fun parseSheets(
        current: StatementImportState,
        sheets: List<List<List<String>>>,
        mappingFor: (List<List<String>>) -> ColumnMapping,
    ): Pair<StatementParseResult, ColumnMapping?> {
        val rows = mutableListOf<ParsedStatementRow>()
        var skipped = 0
        var firstMapping: ColumnMapping? = null
        var closingBalance: BigDecimal? = null
        sheets.forEachIndexed { index, sheet ->
            val mapping = mappingFor(sheet)
            if (index == 0) firstMapping = mapping
            val parsed = StatementParser.parseTable(
                sheet,
                mapping,
                current.sheetDate1904?.getOrNull(index) ?: false,
            )
            rows += parsed.rows
            skipped += parsed.skipped
            // Sheets are in workbook order: the last one with a balance is the closing one.
            parsed.closingBalance?.let { closingBalance = it }
        }
        return StatementParseResult(rows, skipped, closingBalance) to firstMapping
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

    // Re-entrancy guard for confirm(): a double tap must not run the import twice
    // (both dedupe passes would otherwise see the same pre-insert snapshot).
    val isImporting = MutableStateFlow(false)

    suspend fun confirm(): Int? {
        if (!isImporting.compareAndSet(expect = false, update = true)) return null
        try {
            val current = state.value
            val rows = selectedRows()
            if (rows.isEmpty()) return 0
            val accountId = effectiveAccountId()
            val transactions = rows.map { row ->
                Transaction(
                    type = row.type.toTransactionType(),
                    value = row.amount,
                    date = row.date,
                    comment = row.comment,
                    accountId = accountId,
                )
            }
            val inserted = spendsRepository.importTransactions(transactions, statementMode = true)

            // Opt-in anchor: the statement's closing balance is "as of" its last row, so the
            // snapshot is dated at the END of that day - every imported movement is absorbed
            // into it and anything dated later still counts on top. Never guessed FX, never
            // saved unless the user asked.
            val anchor = closingBalanceAnchor(
                optIn = saveClosingBalance.value,
                closingBalance = current?.closingBalance,
                accountId = accountId,
            )
            if (anchor != null) {
                val lastRowDate = rows.maxOf { it.date }
                spendsRepository.saveBalanceSnapshot(
                    accountId = anchor.accountId,
                    balance = anchor.balance,
                    date = Date(roundToDay(lastRowDate).time + DAY - 1000),
                )
            }

            clear()
            return inserted
        } finally {
            isImporting.value = false
        }
    }
}
