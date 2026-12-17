package com.danilkinkin.buckwheat.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.PendingCapture
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.statementimport.StatementParser
import java.math.BigDecimal
import java.text.DateFormat
import com.danilkinkin.buckwheat.ui.featureCardShape

@Composable
fun PendingCapturesSheet(
    viewModel: PendingCapturesViewModel = hiltViewModel(),
    spendsViewModel: com.danilkinkin.buckwheat.data.SpendsViewModel = hiltViewModel(),
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val captures by viewModel.captures.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val multiAccountEnabled by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.pending_captures_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(start = 24.dp, end = 24.dp, bottom = navigationBarHeight),
            ) {
                if (captures.isEmpty()) {
                    Text(
                        text = stringResource(R.string.pending_captures_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                } else {
                    captures.forEach { capture ->
                        // Key by id so removing a row above does not shift per-row
                        // remember(capture.id) state onto the wrong capture.
                        key(capture.id) {
                            PendingCaptureRow(
                                capture = capture,
                                accounts = if (multiAccountEnabled) accounts else emptyList(),
                                onConfirm = { amount, merchant, accountId, category ->
                                    viewModel.confirm(capture, amount, merchant, accountId, category)
                                },
                                onDiscard = { viewModel.discard(capture) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PendingCaptureRow(
    capture: PendingCapture,
    accounts: List<Account>,
    onConfirm: (BigDecimal, String, Long?, String?) -> Unit,
    onDiscard: () -> Unit,
) {
    var amountText by remember(capture.id) {
        mutableStateOf(capture.amount.toPlainString())
    }
    var merchantText by remember(capture.id) {
        mutableStateOf(capture.merchant)
    }
    var accountId by remember(capture.id) {
        mutableStateOf(capture.accountId)
    }
    var category by remember(capture.id) {
        mutableStateOf<String?>(null)
    }
    val dateText = remember(capture.detectedAt) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(capture.detectedAt)
    }
    val parsedAmount = StatementParser.parseStatementAmount(amountText)
    val canConfirm = parsedAmount != null && parsedAmount > BigDecimal.ZERO

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = featureCardShape,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
    ) {
        Text(
            text = stringResource(
                if (capture.type == TransactionType.INCOME) {
                    R.string.pending_capture_type_income
                } else {
                    R.string.pending_capture_type_spend
                },
            ) + " · " + dateText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        OutlinedTextField(
            value = amountText,
            onValueChange = { amountText = it },
            label = { Text(stringResource(R.string.pending_capture_amount)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            singleLine = true,
        )
        OutlinedTextField(
            value = merchantText,
            onValueChange = { merchantText = it },
            label = { Text(stringResource(R.string.pending_capture_merchant)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            singleLine = true,
        )
        if (accounts.isNotEmpty()) {
            val effectiveAccountId = accountId
                ?: com.danilkinkin.buckwheat.accounts.AccountBalances.defaultAccountId(accounts)
                ?: accounts.first().id
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                accounts.forEach { account ->
                    FilterChip(
                        selected = account.id == effectiveAccountId,
                        onClick = { accountId = account.id },
                        label = { Text(account.name) },
                    )
                }
            }
        }
        if (capture.type == TransactionType.SPENT) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = category == null,
                    onClick = { category = null },
                    label = { Text(stringResource(R.string.bulk_no_category)) },
                )
                SpendCategory.entries.forEach { spendCategory ->
                    FilterChip(
                        selected = category == spendCategory.name,
                        onClick = { category = spendCategory.name },
                        label = { Text(stringResource(spendCategory.labelRes)) },
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            Button(
                onClick = {
                    parsedAmount?.let {
                        onConfirm(it, merchantText, accountId ?: com.danilkinkin.buckwheat.accounts.AccountBalances.defaultAccountId(accounts), category)
                    }
                },
                enabled = canConfirm,
            ) {
                Text(stringResource(R.string.pending_capture_confirm))
            }
            TextButton(onClick = onDiscard) {
                Text(stringResource(R.string.pending_capture_discard))
            }
        }
    }
    }
}
