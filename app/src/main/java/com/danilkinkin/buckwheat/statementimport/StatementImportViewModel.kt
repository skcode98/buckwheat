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
import java.time.ZoneId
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
    val invalidDates: Int = 0,
    val invalidAmounts: Int = 0,
    // Raw CSV/XLSX table retained so the Advanced mapping can re-parse instantly.
    val sheetIndex: Int = 0,
    val sheetNames: List<String> = emptyList(),
    val sourceTable: List<List<String>>? = null,
    val currentMapping: ColumnMapping? = null,
    val isPdf: Boolean = false,
    val readLines: Boolean = false,
    // Raw text lines read from a PDF, for line-mode re-parse and zero-row diagnostics.
    val sourceLines: List<String> = emptyList(),
    // Keep each sheet separate: columns and date systems can differ.
    val sheetTables: List<List<List<String>>>? = null,
    val sheetDate1904: List<Boolean>? = null,
    // Bank-reported closing balance of the statement, when the file carries one.
    // Optional anchor source: never saved unless the user opts in.
    val closingBalance: BigDecimal? = null,
    val templateMatch: CsvTemplateMatch? = null,
    val issues: List<ImportIssue> = emptyList(),
    val transferPairs: TransferPairingResult = TransferPairingResult(emptyList(), emptySet()),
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
        sheetNames: List<String> = emptyList(),
        sheetTables: List<List<List<String>>>? = null,
        sheetDate1904: List<Boolean>? = null,
        sourceLines: List<String> = emptyList(),
    ) {
        state.value = StatementImportState(
            rows = result.rows,
            skipped = result.skipped,
            invalidDates = result.invalidDates,
            invalidAmounts = result.invalidAmounts,
            sourceTable = sourceTable,
            currentMapping = detectedMapping,
            isPdf = isPdf,
            sourceLines = sourceLines,
            sheetNames = sheetNames,
            sheetTables = sheetTables,
            sheetDate1904 = sheetDate1904,
            closingBalance = result.closingBalance,
            templateMatch = detectTemplateMatch(sourceTable, detectedMapping),
            issues = buildIssues(result.rows, result.skipped, result.invalidDates, result.invalidAmounts),
            transferPairs = buildTransferPairs(result.rows),
        )
        selectedAccountId.value = null
        excludedIndexes.value = emptySet()
        spendsOnly.value = false
        autoExcludedIncomeIndexes = emptySet()
        saveClosingBalance.value = false
    }

    private fun detectTemplateMatch(sourceTable: List<List<String>>?, mapping: ColumnMapping?): CsvTemplateMatch? {
        val headerRow = mapping?.headerRowIndex?.let { sourceTable?.getOrNull(it) } ?: sourceTable?.firstOrNull() ?: return null
        return CsvImportTemplates.match(headerRow, mapping?.headerRowIndex ?: 0)
    }

    private fun buildIssues(
        rows: List<ParsedStatementRow>,
        skipped: Int,
        invalidDates: Int,
        invalidAmounts: Int,
    ): List<ImportIssue> = ImportIssueReport.build(
        totalRows = rows.size,
        invalidDates = invalidDates,
        invalidAmounts = invalidAmounts,
        skipped = skipped,
        excludedRowIndexes = emptySet(),
        ambiguousRowIndexes = buildTransferPairs(rows).ambiguousRowIndexes,
        duplicateRowIndexes = emptySet(),
    )

    private fun buildTransferPairs(rows: List<ParsedStatementRow>): TransferPairingResult {
        val zone = ZoneId.systemDefault()
        return TransferPairing.suggest(rows.mapIndexed { index, row ->
            val signed = if (row.type == com.danilkinkin.buckwheat.parser.MoneyDirection.INCOME) row.amount else row.amount.negate()
            TransferPairingRow(
                rowIndex = index,
                date = row.date.toInstant().atZone(zone).toLocalDate(),
                signedAmount = signed,
                currency = "",
                reference = row.comment,
            )
        })
    }

    fun selectAccount(accountId: Long) {
        if (accountId != selectedAccountId.value) saveClosingBalance.value = false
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
        saveClosingBalance.value = false
        excludedIndexes.value = if (index in excludedIndexes.value) {
            autoExcludedIncomeIndexes -= index
            excludedIndexes.value - index
        } else {
            excludedIndexes.value + index
        }
    }

    fun setSpendsOnly(enabled: Boolean) {
        saveClosingBalance.value = false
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

    // Apply to just the reviewed worksheet. Never reinterpret other sheets with
    // column positions chosen for a different layout.
    suspend fun applyMapping(mapping: ColumnMapping?, sheet: Int, readLines: Boolean = false) {
        val current = state.value ?: return
        if (readLines && !current.isPdf) return
        val table = current.sheetTables?.getOrNull(sheet) ?: current.sourceTable ?: return
        val fields = mapping ?: StatementParser.detectColumns(table)
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            if (readLines) {
                val lines = current.sourceLines.ifEmpty { table.map { it.joinToString(" ") } }
                StatementParser.parseTextLines(lines, fields.dateOrder)
            } else StatementParser.parseTable(table, fields, current.sheetDate1904?.getOrNull(sheet) ?: false)
        }
        if (state.value !== current) return
        state.value = current.copy(
            rows = result.rows,
            skipped = result.skipped,
            invalidDates = result.invalidDates,
            invalidAmounts = result.invalidAmounts,
            currentMapping = fields,
            readLines = readLines,
            sourceTable = table,
            sheetIndex = sheet,
            closingBalance = result.closingBalance,
            templateMatch = detectTemplateMatch(table, fields),
            issues = buildIssues(result.rows, result.skipped, result.invalidDates, result.invalidAmounts),
            transferPairs = buildTransferPairs(result.rows),
        )
        excludedIndexes.value = emptySet()
        spendsOnly.value = false
        autoExcludedIncomeIndexes = emptySet()
        saveClosingBalance.value = false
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
                optIn = saveClosingBalance.value && rows.size == current?.rows?.size && current?.skipped == 0,
                closingBalance = current?.closingBalance,
                accountId = accountId,
            )
            if (anchor != null) {
                val zone = ZoneId.systemDefault()
                val day = rows.maxOf { it.date }.toInstant().atZone(zone).toLocalDate()
                val nextDay = day.plusDays(1).atStartOfDay(zone).toInstant()
                spendsRepository.saveBalanceSnapshot(
                    accountId = anchor.accountId,
                    balance = anchor.balance,
                    date = Date.from(nextDay.minusMillis(1)),
                )
            }

            clear()
            return inserted
        } finally {
            isImporting.value = false
        }
    }
}
