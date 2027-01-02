package com.danilkinkin.buckwheat.statementimport

import com.danilkinkin.buckwheat.ui.PrimaryAction
import com.danilkinkin.buckwheat.base.SheetHeading

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.parser.StatementDateOrder
import com.danilkinkin.buckwheat.parser.ColumnMapping
import com.danilkinkin.buckwheat.parser.MoneyDirection
import com.danilkinkin.buckwheat.parser.StatementParser
import com.danilkinkin.buckwheat.ui.colorExpense
import com.danilkinkin.buckwheat.ui.colorIncome
import com.danilkinkin.buckwheat.util.prettyDate
import kotlinx.coroutines.launch
import java.math.RoundingMode

const val STATEMENT_IMPORT_SHEET = "statement_import"

private const val PREVIEW_ROW_LIMIT = 30

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatementImportSheet(
    appViewModel: AppViewModel = hiltViewModel(),
    importViewModel: StatementImportViewModel = hiltViewModel(),
    spendsViewModel: com.danilkinkin.buckwheat.data.SpendsViewModel = hiltViewModel(),
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val state by importViewModel.state.collectAsStateWithLifecycle()
    val accounts by importViewModel.accounts.collectAsStateWithLifecycle()
    val multiAccountEnabled by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()
    val selectedAccountId by importViewModel.selectedAccountId.collectAsStateWithLifecycle()
    val excludedIndexes by importViewModel.excludedIndexes.collectAsStateWithLifecycle()
    val spendsOnly by importViewModel.spendsOnly.collectAsStateWithLifecycle()
    val saveClosingBalance by importViewModel.saveClosingBalance.collectAsStateWithLifecycle()
    val isImporting by importViewModel.isImporting.collectAsStateWithLifecycle()

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    var updating by remember { mutableStateOf(false) }
    var failure by remember(state) { mutableStateOf(false) }
    fun update(mapping: ColumnMapping?, index: Int, readLines: Boolean = false) {
        if (updating || isImporting) return
        updating = true
        coroutineScope.launch {
            try {
                importViewModel.applyMapping(mapping, index, readLines)
            } finally {
                updating = false
            }
        }
    }

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.statement_import_title))
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = navigationBarHeight),
            ) {
                val current = state
                if (current == null) {
                    Text(
                        text = stringResource(R.string.statement_import_no_rows),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                } else if (updating || isImporting) {
                    CircularProgressIndicator()
                } else {
                    var draft by remember(current) { mutableStateOf(current.currentMapping) }
                    var readLines by remember(current) { mutableStateOf(current.readLines) }
                    val pending = draft != current.currentMapping || readLines != current.readLines
                    current.sheetTables?.let { sheets ->
                        MappingDropdown(
                            label = stringResource(R.string.statement_worksheet),
                            selectedIndex = current.sheetIndex,
                            options = sheets.indices.map { index ->
                                current.sheetNames.getOrNull(index)?.takeIf { it.isNotBlank() }
                                    ?: stringResource(R.string.statement_sheet, index + 1)
                            },
                            allowNone = false,
                            onSelect = { if (it != current.sheetIndex) update(null, it) },
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.statement_import_counts,
                            current.rows.size,
                            current.skipped,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (current.invalidDates + current.invalidAmounts > 0) {
                        Text(
                            stringResource(R.string.statement_skip_reasons, current.invalidDates, current.invalidAmounts),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    current.templateMatch?.let { match ->
                        Text(
                            stringResource(
                                R.string.statement_import_template_match,
                                match.templateName,
                                (match.confidence * 100).toInt(),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (current.transferPairs.suggestions.isNotEmpty() || current.transferPairs.ambiguousRowIndexes.isNotEmpty()) {
                        Text(
                            stringResource(
                                R.string.statement_import_transfer_pairs,
                                current.transferPairs.suggestions.size,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (current.issues.isNotEmpty()) {
                        Text(
                            stringResource(R.string.statement_import_issues_title),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        current.issues.take(4).forEach { issue ->
                            Text(
                                stringResource(
                                    R.string.statement_import_issue_line,
                                    issue.code.name.lowercase(),
                                    issue.count,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (current.rows.isEmpty() && current.sourceLines.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.statement_source_preview),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = current.sourceLines.filter { it.isNotBlank() }.take(15)
                                .joinToString("\n") { it.take(120) },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    if (multiAccountEnabled) {
                        Text(
                            text = stringResource(R.string.statement_import_account_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    if (multiAccountEnabled && accounts.isNotEmpty()) {
                        val effectiveAccountId = selectedAccountId
                            ?: com.danilkinkin.buckwheat.accounts.AccountBalances.defaultAccountId(accounts)
                            ?: accounts.first().id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            accounts.forEach { account ->
                                FilterChip(
                                    selected = account.id == effectiveAccountId,
                                    onClick = { importViewModel.selectAccount(account.id) },
                                    label = { Text(account.name) },
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    // Totals by direction + selected count: a wrong-column parse is
                    // visible here before anything is written.
                    val totals = remember(current.rows, excludedIndexes) {
                        var expenses = 0
                        var income = 0
                        var spent = java.math.BigDecimal.ZERO
                        var received = java.math.BigDecimal.ZERO
                        current.rows.forEachIndexed { index, row ->
                            if (index !in excludedIndexes) {
                                if (row.type == MoneyDirection.SPENT) {
                                    expenses++
                                    spent += row.amount
                                } else {
                                    income++
                                    received += row.amount
                                }
                            }
                        }
                        ImportTotals(expenses, spent, income, received)
                    }
                    val selectedCount = totals.expenses + totals.income
                    Text(
                        text = stringResource(
                            R.string.statement_import_summary,
                            totals.expenses,
                            totals.spent
                                .setScale(2, RoundingMode.HALF_EVEN).toPlainString(),
                            totals.income,
                            totals.received
                                .setScale(2, RoundingMode.HALF_EVEN).toPlainString(),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(
                            R.string.statement_import_selected_count,
                            selectedCount,
                            current.rows.size,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.statement_import_spends_only),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = stringResource(R.string.statement_import_spends_only_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = spendsOnly,
                            onCheckedChange = { importViewModel.setSpendsOnly(it) },
                        )
                    }
                    // Bank anchor, opt-in and only when the statement actually reported a
                    // closing balance: saves it as a BalanceSnapshot checkpoint on import.
                    val complete = current.skipped == 0 && excludedIndexes.isEmpty()
                    if (current.closingBalance != null && !complete) {
                        Text(stringResource(R.string.statement_partial_balance), style = MaterialTheme.typography.bodySmall)
                    }
                    current.closingBalance?.takeIf { complete }?.let { closingBalance ->
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    importViewModel.setSaveClosingBalance(!saveClosingBalance)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.statement_import_save_balance),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.statement_import_save_balance_desc,
                                        closingBalance.setScale(2, RoundingMode.HALF_EVEN).toPlainString(),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Checkbox(
                                checked = saveClosingBalance,
                                onCheckedChange = { importViewModel.setSaveClosingBalance(it) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (current.isPdf) {
                        Text(
                            text = stringResource(R.string.statement_import_mapping_pdf_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.statement_lines), Modifier.weight(1f))
                            Switch(readLines, { readLines = it })
                        }
                        if (readLines) Text(stringResource(R.string.statement_lines_active))
                    }
                    val mappingDraft = draft
                    if (current.sourceTable != null && mappingDraft != null) {
                        ColumnMappingSection(
                            state = current, initial = mappingDraft, readLines = readLines,
                            onChange = { draft = it },
                            onApply = { update(it, current.sheetIndex, readLines) },
                        )
                    }
                    if (pending) Text(stringResource(R.string.statement_pending), color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.statement_import_preview_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    var limit by remember(current) { mutableStateOf(PREVIEW_ROW_LIMIT) }
                    current.rows.subList(0, minOf(limit, current.rows.size)).forEachIndexed { index, row ->
                        if (index > 0) {
                            HorizontalDivider()
                        }
                        val excluded = index in excludedIndexes
                        val dimAlpha = if (excluded) 0.35f else 1f
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = !excluded,
                                onCheckedChange = { importViewModel.toggleRow(index) },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = prettyDate(row.date),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                        .copy(alpha = 0.5f * dimAlpha),
                                )
                                if (row.comment.isNotEmpty()) {
                                    Text(
                                        text = row.comment,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = dimAlpha),
                                    )
                                }
                            }
                            Text(
                                text = (if (row.type == MoneyDirection.INCOME) "+" else "-") +
                                    row.amount.setScale(2, RoundingMode.HALF_EVEN).toPlainString(),
                                style = MaterialTheme.typography.titleSmall,
                                color = if (row.type == MoneyDirection.INCOME) {
                                    colorIncome
                                } else {
                                    colorExpense
                                }.copy(alpha = dimAlpha),
                            )
                        }
                    }
                    if (current.rows.size > limit) {
                        TextButton(onClick = { limit += PREVIEW_ROW_LIMIT }) {
                            Text(stringResource(R.string.statement_more, current.rows.size - limit))
                        }
                    }
                    if (failure) Text(stringResource(R.string.import_save_failed), color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(16.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        TextButton(
                            enabled = !isImporting,
                            onClick = {
                                importViewModel.clear()
                                appViewModel.closeSheet(STATEMENT_IMPORT_SHEET)
                            },
                        ) {
                            Text(stringResource(R.string.cancel))
                        }
                        Spacer(Modifier.weight(1f))
                        PrimaryAction(
                            enabled = selectedCount > 0 && !pending && !isImporting,
                            onClick = {
                                coroutineScope.launch {
                                    try {
                                        val inserted = importViewModel.confirm() ?: return@launch
                                        appViewModel.closeSheet(STATEMENT_IMPORT_SHEET)
                                        appViewModel.showSnackbar(context.getString(
                                            R.string.statement_result, inserted, selectedCount - inserted,
                                        ))
                                    } catch (cancel: kotlinx.coroutines.CancellationException) {
                                        throw cancel
                                    } catch (_: Exception) {
                                        failure = true
                                    }
                                }
                            },
                        ) {
                            if (isImporting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text(stringResource(R.string.statement_import_confirm))
                            }
                        }
                    }
                }
            }
        }
    }
}

// Advanced section: manual column mapping for CSV/XLSX statements whose headers
// auto-detection got wrong. Defaults are the detected mapping; choosing a source
// column per field and tapping Apply re-parses the retained table immediately
// (row exclusions and the spends-only switch reset, since indexes change meaning).
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnMappingSection(
    state: StatementImportState,
    initial: ColumnMapping,
    readLines: Boolean,
    onChange: (ColumnMapping) -> Unit,
    onApply: (ColumnMapping) -> Unit,
) {
    val table = state.sourceTable ?: return
    var expanded by remember(state, readLines) { mutableStateOf(state.rows.isEmpty() || readLines != state.readLines) }
    val draft = initial
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var suggesting by remember { mutableStateOf(false) }
    var suggestJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var message by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxWidth()) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(stringResource(R.string.statement_import_advanced_title))
        }
        if (expanded) {
            MappingDropdown(
                label = stringResource(R.string.statement_date_order),
                selectedIndex = draft.dateOrder.ordinal,
                options = listOf(R.string.statement_auto, R.string.statement_dmy, R.string.statement_mdy,
                    R.string.statement_ymd).map { stringResource(it) },
                allowNone = false,
                onSelect = { onChange(draft.copy(dateOrder = StatementDateOrder.entries[it])) },
            )
            if (readLines) {
                PrimaryAction(onClick = { onApply(draft) }) { Text(stringResource(R.string.statement_apply)) }
                return@Column
            }
            val candidates = table.indices.take(50)
            val headerLabels = candidates.map { idx ->
                val preview = table[idx].take(3).joinToString(" | ") { it.trim().take(18) }
                stringResource(R.string.statement_header, idx + 1, preview)
            }
            MappingDropdown(
                label = stringResource(R.string.statement_import_mapping_header_row),
                selectedIndex = draft.headerRowIndex,
                options = headerLabels,
                none = stringResource(R.string.statement_no_header),
                onSelect = { idx ->
                    onChange(StatementParser.mappingForHeaderRow(table, idx).copy(
                        dateOrder = draft.dateOrder, positiveIsExpense = draft.positiveIsExpense,
                    ))
                    message = 0
                },
            )
            val header = table.getOrNull(draft.headerRowIndex).orEmpty()
            val sample = table.getOrNull(draft.headerRowIndex + 1).orEmpty()
            val width = remember(table) { table.maxOfOrNull { it.size } ?: 0 }
            val columnLabels = (0 until width).map { i ->
                val label = listOfNotNull(header.getOrNull(i), sample.getOrNull(i))
                    .joinToString(" · ") { it.trim().take(32) }
                stringResource(R.string.statement_column, i + 1, label)
            }
            if (header.isNotEmpty()) {
                if (suggesting) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.statement_ai_working),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(onClick = { suggestJob?.cancel() }) {
                            Text(stringResource(R.string.cancel))
                        }
                    }
                } else {
                    TextButton(onClick = {
                        suggesting = true
                        message = 0
                        suggestJob = scope.launch {
                            val proposal = try {
                                suggestMapping(context, header, draft)
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                null
                            } catch (_: Exception) { null }
                            suggesting = false
                            suggestJob = null
                            message = if (proposal == null) R.string.statement_ai_failed else R.string.statement_ai_ready
                            if (proposal != null) onChange(proposal)
                        }
                    }) { Text(stringResource(R.string.statement_ai)) }
                }
                if (message != 0) Text(stringResource(message))
            }
            MappingDropdown(
                label = stringResource(R.string.statement_import_mapping_field_date),
                selectedIndex = draft.dateIndex,
                options = columnLabels,
                onSelect = { onChange(draft.copy(dateIndex = it)) },
            )
            MappingDropdown(
                label = stringResource(R.string.statement_import_mapping_field_description),
                selectedIndex = draft.descriptionIndex,
                options = columnLabels,
                onSelect = { onChange(draft.copy(descriptionIndex = it)) },
            )
            MappingDropdown(
                label = stringResource(R.string.statement_import_mapping_field_amount),
                selectedIndex = draft.amountIndex,
                options = columnLabels,
                onSelect = { onChange(draft.copy(amountIndex = it)) },
            )
            MappingDropdown(
                label = stringResource(R.string.statement_import_mapping_field_debit),
                selectedIndex = draft.debitIndex,
                options = columnLabels,
                onSelect = { onChange(draft.copy(debitIndex = it)) },
            )
            MappingDropdown(
                label = stringResource(R.string.statement_import_mapping_field_credit),
                selectedIndex = draft.creditIndex,
                options = columnLabels,
                onSelect = { onChange(draft.copy(creditIndex = it)) },
            )
            MappingDropdown(
                label = stringResource(R.string.statement_import_mapping_field_type),
                selectedIndex = draft.typeIndex,
                options = columnLabels,
                onSelect = { onChange(draft.copy(typeIndex = it)) },
            )
            MappingDropdown(
                label = stringResource(R.string.statement_balance),
                selectedIndex = draft.balanceIndex,
                options = columnLabels,
                onSelect = { onChange(draft.copy(balanceIndex = it)) },
            )
            if (draft.amountIndex >= 0 && draft.debitIndex < 0 && draft.creditIndex < 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.statement_sign), Modifier.weight(1f))
                    Switch(draft.positiveIsExpense, { onChange(draft.copy(positiveIsExpense = it)) })
                }
            }
            if (!draft.isUsable) Text(stringResource(R.string.statement_required))
            PrimaryAction(
                onClick = { onApply(draft) },
                enabled = draft.isUsable,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text(stringResource(R.string.statement_apply))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MappingDropdown(
    label: String,
    selectedIndex: Int,
    options: List<String>,
    allowNone: Boolean = true,
    none: String? = null,
    onSelect: (Int) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val noneLabel = none ?: stringResource(R.string.statement_import_mapping_none)
    val selectedLabel = options.getOrNull(selectedIndex) ?: noneLabel

    // The field is disabled on purpose: an enabled read-only TextField consumes the
    // tap for focus and the menu never opens. Disabled fields pass clicks through to
    // the wrapping Box; explicit colors keep it looking like a normal field.
    Box(
        Modifier
            .padding(vertical = 4.dp)
            .clickable { menuExpanded = true },
    ) {
        OutlinedTextField(
            shape = MaterialTheme.shapes.large,
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            enabled = false,
            label = { Text(label) },
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuExpanded)
            },
            colors = OutlinedTextFieldDefaults.colors(
                disabledTextColor = MaterialTheme.colorScheme.onSurface,
                disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledBorderColor = MaterialTheme.colorScheme.outline,
                disabledContainerColor = MaterialTheme.colorScheme.surface,
            ),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        androidx.compose.material3.DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        ) {
            if (allowNone) DropdownMenuItem(
                text = { Text(noneLabel) },
                onClick = {
                    onSelect(-1)
                    menuExpanded = false
                },
            )
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelect(index)
                        menuExpanded = false
                    },
                )
            }
        }
    }
}

private data class ImportTotals(
    val expenses: Int,
    val spent: java.math.BigDecimal,
    val income: Int,
    val received: java.math.BigDecimal,
)
