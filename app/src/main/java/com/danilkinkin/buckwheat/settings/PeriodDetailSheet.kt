package com.danilkinkin.buckwheat.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.base.Divider
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.export.buildAutoExportFileName
import com.danilkinkin.buckwheat.history.categoryLabelFor
import com.danilkinkin.buckwheat.statementimport.PeriodPdfReport
import com.danilkinkin.buckwheat.statementimport.PeriodReportData
import com.danilkinkin.buckwheat.statementimport.XlsxWriter
import com.danilkinkin.buckwheat.statementimport.buildPeriodReportData
import com.danilkinkin.buckwheat.ui.LocalCategoryOverrides
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.prettyDate
import com.danilkinkin.buckwheat.util.toLocalDate
import com.danilkinkin.buckwheat.wallet.FINISH_DATE_SELECTOR_SHEET
import com.danilkinkin.buckwheat.wallet.budgetScopeLabel
import java.math.BigDecimal
import java.util.Date
import kotlinx.coroutines.launch

@Composable
fun PeriodDetailSheet(
    appViewModel: AppViewModel = hiltViewModel(),
    archivesViewModel: ArchivesViewModel = hiltViewModel(),
    categoriesManagementViewModel: CategoriesManagementViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val period by archivesViewModel.selectedPeriod.collectAsStateWithLifecycle()
    val spends by archivesViewModel.selectedPeriodSpends.collectAsStateWithLifecycle()
    val reportTransactions by archivesViewModel.selectedPeriodTransactions.collectAsStateWithLifecycle()
    val allCategories by categoriesManagementViewModel.allCategories.collectAsStateWithLifecycle()
    val categoryEmojis = remember(allCategories) {
        allCategories.associate { it.name to it.emoji }
    }

    var showDeleteDialog by remember { mutableStateOf(false) }

    val accounts by spendsViewModel.accounts.collectAsStateWithLifecycle()
    var pendingReport by remember { mutableStateOf<PeriodReportData?>(null) }
    val exportSuccess = stringResource(R.string.period_report_export_success)
    val exportFailed = stringResource(R.string.export_to_csv_failed)

    val amountsHidden = com.danilkinkin.buckwheat.util.NumberDisplayConfig.maskAmounts
    val pdfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        val report = pendingReport
        pendingReport = null
        if (uri == null || report == null) return@rememberLauncherForActivityResult
        if (amountsHidden) {
            appViewModel.showSnackbar(context.getString(R.string.amounts_hidden))
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    PeriodPdfReport.writePeriodPdf(report, stream)
                } ?: error("No output stream for $uri")
                appViewModel.showSnackbar(exportSuccess)
            }.onFailure {
                appViewModel.showSnackbar(exportFailed)
            }
        }
    }

    val xlsxExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        ),
    ) { uri ->
        val report = pendingReport
        pendingReport = null
        if (uri == null || report == null) return@rememberLauncherForActivityResult
        if (amountsHidden) {
            appViewModel.showSnackbar(context.getString(R.string.amounts_hidden))
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(XlsxWriter.buildPeriodXlsx(report))
                } ?: error("No output stream for $uri")
                appViewModel.showSnackbar(exportSuccess)
            }.onFailure {
                appViewModel.showSnackbar(exportFailed)
            }
        }
    }

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    period?.let { p ->
        val currency = ExtendCurrency.getInstance(p.currencyCode)

        if (showDeleteDialog) {
            AlertDialog(
                onDismissRequest = { showDeleteDialog = false },
                title = { Text(stringResource(R.string.past_periods_delete_title), style = MaterialTheme.typography.titleLarge) },
                text = {
                    Text(
                        stringResource(
                            R.string.past_periods_delete_message,
                            prettyDate(p.startDate, showTime = false, forceShowDate = true),
                            prettyDate(p.finishDate, showTime = false, forceShowDate = true),
                        )
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            archivesViewModel.deletePeriod(p.id)
                            showDeleteDialog = false
                            appViewModel.closeSheet(PERIOD_DETAIL_SHEET)
                            appViewModel.showSnackbar(context.getString(R.string.past_periods_deleted))
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text(stringResource(R.string.history_actions_delete))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteDialog = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }

        Surface(
            modifier = Modifier.padding(top = localBottomSheetScrollState.topPadding),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column {
                SheetHeading(stringResource(R.string.period_detail_title))
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = navigationBarHeight),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    // Summary/charts respect the plan's account scope; the exported
                    // report is scoped the same way (income rows are always kept), and
                    // only the full row list below shows every transaction.
                    val periodScope = parseAccountIds(p.accountIds)
                    val defaultAccountId = if (periodScope.isEmpty()) {
                        null
                    } else {
                        AccountBalances.defaultAccountId(accounts)
                    }
                    val summarySpends = spends.map { it.toTransaction() }
                        .filter { isAccountInBudgetScope(it.accountId, periodScope, defaultAccountId) }

                    item {
                        budgetScopeLabel(p.periodType, p.accountIds)?.let { label ->
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                        PeriodSummaryCard(
                            summary = buildPeriodSummary(
                                startDate = p.startDate,
                                finishDate = p.finishDate,
                                actualFinishDate = p.actualFinishDate,
                                budget = p.budget,
                                spends = summarySpends,
                            ),
                            spends = summarySpends,
                            currency = currency,
                            categoryEmojis = categoryEmojis,
                            onEditDates = {
                                appViewModel.openSheet(
                                    PathState(
                                        name = FINISH_DATE_SELECTOR_SHEET,
                                        args = mapOf(
                                            "initialStartDate" to p.startDate,
                                            "initialDate" to p.finishDate,
                                            "disableBeforeDate" to null,
                                            "disableAfterDate" to null,
                                        ),
                                        callback = { result ->
                                            if (!result.containsKey("finishDate")) return@PathState
                                            val finishDate = result["finishDate"] as? Date ?: return@PathState
                                            val startDate = result["startDate"] as? Date ?: return@PathState
                                            coroutineScope.launch {
                                                archivesViewModel.updatePeriodDates(
                                                    p.id,
                                                    startDate,
                                                    finishDate,
                                                )
                                                appViewModel.showSnackbar(
                                                    context.getString(R.string.period_dates_updated)
                                                )
                                            }
                                        }
                                    )
                                )
                            },
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        PeriodBudgetEditor(
                            budget = p.budget,
                            currency = currency,
                            onSave = { newBudget ->
                                coroutineScope.launch {
                                    archivesViewModel.updatePeriodBudget(p.id, newBudget)
                                    appViewModel.showSnackbar(
                                        context.getString(R.string.period_budget_updated)
                                    )
                                }
                            },
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        val reportData = remember(p, reportTransactions, accounts, summarySpends) {
                            buildPeriodReportData(
                                title = context.getString(R.string.period_report_title),
                                summary = buildPeriodSummary(
                                    startDate = p.startDate,
                                    finishDate = p.finishDate,
                                    actualFinishDate = p.actualFinishDate,
                                    budget = p.budget,
                                    spends = summarySpends,
                                ),
                                // Reports include income rows too; summarySpends is SPENT-only.
                                // Income is never account-scoped, so keep every INCOME row
                                // and scope only the spends - totals then match the
                                // category list above.
                                spends = reportTransactions.map { it.toTransaction() }
                                    .filter {
                                        it.type == TransactionType.INCOME ||
                                            isAccountInBudgetScope(
                                                it.accountId,
                                                periodScope,
                                                defaultAccountId,
                                            )
                                    },
                                accountNames = accounts.associate { it.id to it.name },
                                currencyCode = p.currencyCode,
                            )
                        }
                        val exportFileName = buildAutoExportFileName(
                            stringResource(R.string.export_to_csv_file_name),
                            p.startDate.toLocalDate(),
                            p.finishDate.toLocalDate(),
                        )
                        val share = com.danilkinkin.buckwheat.analytics.rememberShareSummary(
                            appViewModel = appViewModel,
                            currency = currency,
                            report = com.danilkinkin.buckwheat.analytics.report.PeriodReport(
                                reportData.periodStart, reportData.periodEnd, reportData.budget,
                                reportData.totalSpent, reportData.totalIncome, emptyList(),
                            ),
                            spends = summarySpends,
                            includeBudget = true,
                            includeCategories = true,
                        )
                        com.danilkinkin.buckwheat.analytics.ReportActions(
                            onPdf = {
                                if (amountsHidden) {
                                    appViewModel.showSnackbar(context.getString(R.string.amounts_hidden))
                                } else {
                                    pendingReport = reportData
                                    pdfExportLauncher.launch("$exportFileName.pdf")
                                }
                            },
                            onPrint = {
                                if (amountsHidden) {
                                    appViewModel.showSnackbar(context.getString(R.string.amounts_hidden))
                                } else {
                                    runCatching {
                                        val manager =
                                            context.getSystemService(android.content.Context.PRINT_SERVICE) as android.print.PrintManager
                                        val name = "$exportFileName.pdf"
                                        val printer = com.danilkinkin.buckwheat.analytics.report.ReportPrinter(
                                            name, PeriodPdfReport.pageCount(reportData), coroutineScope,
                                        ) { stream, selected ->
                                            stream.write(PeriodPdfReport.buildPeriodPdf(reportData, selected))
                                        }
                                        manager.print(name, printer, null)
                                    }.onFailure { coroutineScope.launch { appViewModel.showSnackbar(exportFailed) } }
                                }
                            },
                            onShare = share,
                            spreadsheet = {
                                if (amountsHidden) {
                                    appViewModel.showSnackbar(context.getString(R.string.amounts_hidden))
                                } else {
                                    pendingReport = reportData
                                    xlsxExportLauncher.launch("$exportFileName.xlsx")
                                }
                            },
                            spreadsheetLabel = stringResource(R.string.period_report_export_excel),
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Divider()
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth()) {
                            TextButton(
                                onClick = { showDeleteDialog = true },
                                modifier = Modifier.heightIn(min = 48.dp),
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_delete_forever),
                                    contentDescription = null,
                                    modifier = Modifier.height(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.past_periods_delete_period))
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    items(spends, key = { it.uid }) { tx ->
                        ArchivedTransactionItem(
                            transaction = tx,
                            currency = currency,
                            categoryEmojis = categoryEmojis,
                        )
                        Divider()
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodBudgetEditor(
    budget: BigDecimal,
    currency: ExtendCurrency,
    onSave: (BigDecimal) -> Unit,
) {
    val context = LocalContext.current
    var budgetText by remember(budget) {
        mutableStateOf(if (budget > BigDecimal.ZERO) budget.toPlainString() else "")
    }
    var isEditing by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.period_budget_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!isEditing) {
                    Text(
                        text = if (budget > BigDecimal.ZERO) {
                            numberFormat(context, budget, currency = currency)
                        } else {
                            stringResource(R.string.period_budget_not_set)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            if (!isEditing) {
                TextButton(onClick = { isEditing = true }) {
                    Text(stringResource(R.string.edit))
                }
            }
        }
        if (isEditing) {
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    shape = MaterialTheme.shapes.large,
                    value = budgetText,
                    onValueChange = { budgetText = it },
                    isError = budgetText.isNotBlank() && com.danilkinkin.buckwheat.util.parsePositiveMoney(budgetText) == null,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text(stringResource(R.string.period_budget_label)) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            com.danilkinkin.buckwheat.util.parsePositiveMoney(budgetText)
                                ?.let {
                                    onSave(it)
                                    isEditing = false
                                }
                        }
                    ),
                )
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = { isEditing = false },
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
    }
}

// Display label for an archived spend row: its comment, or the category name when the comment is
// blank, so no spend row renders as an unnamed date+value pair. Mirrors the main History timeline.
internal fun archivedSpendLabel(comment: String, categoryLabel: String?): String =
    comment.ifBlank { categoryLabel.orEmpty() }

@Composable
private fun ArchivedTransactionItem(
    transaction: ArchivedTransaction,
    currency: ExtendCurrency,
    categoryEmojis: Map<String, String>,
) {
    val context = LocalContext.current
    val overrides = LocalCategoryOverrides.current
    val label = archivedSpendLabel(
        transaction.comment,
        categoryLabelFor(context, transaction.toTransaction(), categoryEmojis, overrides)?.second,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = prettyDate(transaction.date),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (label.isNotEmpty()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Text(
            text = numberFormat(
                context,
                transaction.value,
                currency = currency,
            ),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}
