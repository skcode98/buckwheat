package com.danilkinkin.buckwheat.statementimport

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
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
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.prettyDate
import kotlinx.coroutines.launch

const val STATEMENT_IMPORT_SHEET = "statement_import"

private const val PREVIEW_ROW_LIMIT = 30

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatementImportSheet(
    appViewModel: AppViewModel = hiltViewModel(),
    importViewModel: StatementImportViewModel = hiltViewModel(),
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val state by importViewModel.state.collectAsStateWithLifecycle()
    val accounts by importViewModel.accounts.collectAsStateWithLifecycle()
    val selectedAccountId by importViewModel.selectedAccountId.collectAsStateWithLifecycle()

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    val snackbarSuccess = stringResource(R.string.import_csv_success)

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.statement_import_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, bottom = navigationBarHeight),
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
                    Text(
                        text = stringResource(R.string.statement_import_account_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(4.dp))
                    if (accounts.isNotEmpty()) {
                        val effectiveAccountId = selectedAccountId ?: accounts.first().id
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
                    Text(
                        text = stringResource(R.string.statement_import_preview_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                    Spacer(Modifier.height(8.dp))
                    current.rows.take(PREVIEW_ROW_LIMIT).forEachIndexed { index, row ->
                        if (index > 0) {
                            HorizontalDivider()
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = prettyDate(row.date),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                )
                                if (row.comment.isNotEmpty()) {
                                    Text(
                                        text = row.comment,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                            Text(
                                text = (if (row.type == TransactionType.INCOME) "+" else "-") +
                                    row.amount.setScale(2).toPlainString(),
                                style = MaterialTheme.typography.titleSmall,
                                color = if (row.type == TransactionType.INCOME) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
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
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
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
                        Button(
                            onClick = {
                                coroutineScope.launch {
                                    importViewModel.confirm()
                                    appViewModel.closeSheet(STATEMENT_IMPORT_SHEET)
                                    appViewModel.showSnackbar(snackbarSuccess)
                                }
                            },
                        ) {
                            Text(stringResource(R.string.statement_import_confirm))
                        }
                    }
                }
            }
        }
    }
}
