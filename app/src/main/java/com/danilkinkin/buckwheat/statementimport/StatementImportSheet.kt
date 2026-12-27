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

    val snackbarSuccess = stringResource(R.string.import_csv_success)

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
                } else {
                    Text(
                        text = stringResource(
                            R.string.statement_import_counts,
                            current.rows.size,
                            current.skipped,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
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
                    val spendRows = current.rows.filter { it.type == MoneyDirection.SPENT }
                    val incomeRows = current.rows.filter { it.type == MoneyDirection.INCOME }
                    val selectedCount = current.rows.size - excludedIndexes.size
                    Text(
                        text = stringResource(
                            R.string.statement_import_summary,
                            spendRows.size,
                            spendRows.fold(java.math.BigDecimal.ZERO) { acc, row -> acc + row.amount }
                                .setScale(2, RoundingMode.HALF_EVEN).toPlainString(),
                            incomeRows.size,
                            incomeRows.fold(java.math.BigDecimal.ZERO) { acc, row -> acc + row.amount }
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
                    current.closingBalance?.let { closingBalance ->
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
                    } else if ((current.sourceTable != null || current.sheetTables != null) && current.currentMapping != null) {
                        ColumnMappingSection(
                            state = current,
                            onApply = { mapping -> importViewModel.applyMapping(mapping) },
                            onSetHeaderRow = { rowIndex -> importViewModel.setHeaderRow(rowIndex) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.statement_import_preview_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    current.rows.take(PREVIEW_ROW_LIMIT).forEachIndexed { index, row ->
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
                    if (current.rows.size > PREVIEW_ROW_LIMIT) {
                        Text(
                            text = stringResource(
                                R.string.statement_import_more_rows,
                                current.rows.size - PREVIEW_ROW_LIMIT,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        TextButton(
                            onClick = {
                                importViewModel.clear()
                                appViewModel.closeSheet(STATEMENT_IMPORT_SHEET)
                            },
                        ) {
                            Text(stringResource(R.string.cancel))
                        }
                        Spacer(Modifier.weight(1f))
                        PrimaryAction(
                            enabled = selectedCount > 0 && !isImporting,
                            onClick = {
                                coroutineScope.launch {
                                    // null = a previous confirm() is still running (double tap).
                                    if (importViewModel.confirm() != null) {
                                        appViewModel.closeSheet(STATEMENT_IMPORT_SHEET)
                                        appViewModel.showSnackbar(snackbarSuccess)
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
    onApply: (ColumnMapping) -> Unit,
    onSetHeaderRow: (Int) -> Unit,
) {
    val table = state.sourceTable ?: state.sheetTables?.firstOrNull() ?: return
    val detected = state.currentMapping ?: return
    var expanded by rememberSaveable { mutableStateOf(false) }
    var draft by remember(detected) { mutableStateOf(detected) }

    Column(Modifier.fillMaxWidth()) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(stringResource(R.string.statement_import_advanced_title))
        }
        if (expanded) {
            val candidates = remember(table) { StatementParser.headerRowCandidates(table).ifEmpty { listOf(detected.headerRowIndex).filter { it >= 0 } } }
            if (candidates.isNotEmpty()) {
                val headerLabels = candidates.map { idx ->
                    val preview = table.getOrNull(idx).orEmpty().take(3).joinToString(" | ") { it.trim().take(18) }
                    "Row ${idx + 1}: $preview"
                }
                val selectedCandidate = candidates.indexOf(detected.headerRowIndex).coerceAtLeast(0)
                MappingDropdown(
                    label = stringResource(R.string.statement_import_mapping_header_row),
                    selectedIndex = selectedCandidate,
                    options = headerLabels,
                    onSelect = { pos -> candidates.getOrNull(pos)?.let(onSetHeaderRow) },
                )
            }
            val headerRow = table.getOrNull(detected.headerRowIndex).orEmpty()
            val columnLabels: List<String> = headerRow.indices.map { index ->
                headerRow[index].trim().ifBlank { "Column ${index + 1}" }
            }
            MappingDropdown(
                label = stringResource(R.string.statement_import_mapping_field_date),
                selectedIndex = draft.dateIndex,
                options = columnLabels,
                onSelect = { draft = draft.copy(dateIndex = it) },
            )
            MappingDropdown(
                label = stringResource(R.string.statement_import_mapping_field_description),
                selectedIndex = draft.descriptionIndex,
                options = columnLabels,
                onSelect = { draft = draft.copy(descriptionIndex = it) },
            )
            MappingDropdown(
                label = stringResource(R.string.statement_import_mapping_field_amount),
                selectedIndex = draft.amountIndex,
                options = columnLabels,
                onSelect = { draft = draft.copy(amountIndex = it) },
            )
            MappingDropdown(
                label = stringResource(R.string.statement_import_mapping_field_debit),
                selectedIndex = draft.debitIndex,
                options = columnLabels,
                onSelect = { draft = draft.copy(debitIndex = it) },
            )
            MappingDropdown(
                label = stringResource(R.string.statement_import_mapping_field_credit),
                selectedIndex = draft.creditIndex,
                options = columnLabels,
                onSelect = { draft = draft.copy(creditIndex = it) },
            )
            MappingDropdown(
                label = stringResource(R.string.statement_import_mapping_field_type),
                selectedIndex = draft.typeIndex,
                options = columnLabels,
                onSelect = { draft = draft.copy(typeIndex = it) },
            )
            PrimaryAction(
                onClick = { onApply(draft) },
                enabled = draft.isUsable,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text(stringResource(R.string.statement_import_confirm))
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
    onSelect: (Int) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val noneLabel = stringResource(R.string.statement_import_mapping_none)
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
            DropdownMenuItem(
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
