package com.danilkinkin.buckwheat.capture

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.base.emptyStateIconGradient
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.CaptureStatus
import com.danilkinkin.buckwheat.data.entities.PendingCapture
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.parser.StatementParser
import com.danilkinkin.buckwheat.ui.colorExpense
import com.danilkinkin.buckwheat.ui.colorIncome
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.util.numberFormat
import java.math.BigDecimal
import java.text.DateFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PendingCapturesSheet(
    initialFilter: CaptureListFilter = CaptureListFilter.OPEN,
    viewModel: PendingCapturesViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val captures by viewModel.captures.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
    val multiAccountEnabled by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(initialFilter) }
    val visibleCaptures = remember(captures, filter) { captures.filter(filter::matches) }

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.pending_captures_title))
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = navigationBarHeight),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CaptureListFilter.entries.forEach { entry ->
                        FilterChip(
                            selected = filter == entry,
                            onClick = { filter = entry },
                            label = { Text(stringResource(entry.labelRes())) },
                        )
                    }
                }
                if (captures.isEmpty()) {
                    EmptyState(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        icon = painterResource(R.drawable.ic_notifications),
                        iconBackground = emptyStateIconGradient(),
                        description = stringResource(R.string.pending_captures_empty),
                    )
                } else if (visibleCaptures.isEmpty()) {
                    Text(
                        text = stringResource(R.string.pending_captures_empty_filter),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                } else {
                    visibleCaptures.forEach { capture ->
                        // Key by id so removing a row above does not shift per-row
                        // remember(capture.id) state onto the wrong capture.
                        key(capture.id) {
                            if (CaptureDedupPolicy.isTerminal(capture.status)) {
                                ResolvedCaptureRow(
                                    capture = capture,
                                    currency = currency,
                                    onDelete = { viewModel.deleteCapture(capture) },
                                )
                            } else {
                                PendingCaptureRow(
                                    capture = capture,
                                    accounts = if (multiAccountEnabled) accounts else emptyList(),
                                    currency = currency,
                                    onFindCandidate = { viewModel.findMergeCandidate(capture) },
                                    onMerge = { transaction, category, accountId ->
                                        viewModel.merge(capture, transaction, category, accountId)
                                    },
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
}

private fun CaptureListFilter.labelRes(): Int = when (this) {
    CaptureListFilter.OPEN -> R.string.pending_captures_filter_open
    CaptureListFilter.NEEDS_REVIEW -> R.string.pending_captures_filter_needs_review
    CaptureListFilter.RESOLVED -> R.string.pending_captures_filter_resolved
}

internal fun CaptureStatus.labelRes(): Int = when (this) {
    CaptureStatus.PENDING -> R.string.pending_capture_status_pending
    CaptureStatus.NEEDS_REVIEW -> R.string.pending_capture_status_needs_review
    CaptureStatus.READY -> R.string.pending_capture_status_ready
    CaptureStatus.CONFIRMED -> R.string.pending_capture_status_confirmed
    CaptureStatus.MERGED -> R.string.pending_capture_status_merged
    CaptureStatus.DISMISSED -> R.string.pending_capture_status_dismissed
    CaptureStatus.DUPLICATE -> R.string.pending_capture_status_duplicate
    CaptureStatus.FAILED -> R.string.pending_capture_status_failed
}

@Composable
internal fun CaptureStatusPill(status: CaptureStatus) {
    val colors = when (status) {
        CaptureStatus.NEEDS_REVIEW -> MaterialTheme.colorScheme.tertiaryContainer to
            MaterialTheme.colorScheme.onTertiaryContainer

        CaptureStatus.PENDING, CaptureStatus.READY -> MaterialTheme.colorScheme.secondaryContainer to
            MaterialTheme.colorScheme.onSecondaryContainer

        else -> MaterialTheme.colorScheme.surfaceContainerHighest to
            MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(color = colors.first, shape = MaterialTheme.shapes.small) {
        Text(
            text = stringResource(status.labelRes()),
            style = MaterialTheme.typography.labelSmall,
            color = colors.second,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PendingCaptureRow(
    capture: PendingCapture,
    accounts: List<Account>,
    currency: ExtendCurrency,
    onFindCandidate: suspend () -> CaptureMergeCandidate?,
    onMerge: (Transaction, String?, Long?) -> Unit,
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
    var mergeCandidate by remember(capture.id) {
        mutableStateOf<CaptureMergeCandidate?>(null)
    }
    // Only rows the matcher already scored (or linked) get a merge panel; re-score them
    // here because the candidate transaction id is not persisted for NEEDS_REVIEW rows.
    val showsMergePanel = capture.status == CaptureStatus.NEEDS_REVIEW ||
        capture.mergeScore != null ||
        capture.linkedTransactionId != null
    LaunchedEffect(capture.id, showsMergePanel) {
        mergeCandidate = if (showsMergePanel) onFindCandidate() else null
    }
    val dateText = remember(capture.detectedAt) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(capture.detectedAt)
    }
    val parsedAmount = StatementParser.parseStatementAmount(amountText)
    val canConfirm = parsedAmount != null && parsedAmount > BigDecimal.ZERO
    val effectiveAccountId = accountId
        ?: com.danilkinkin.buckwheat.accounts.AccountBalances.defaultAccountId(accounts)
        ?: accounts.firstOrNull()?.id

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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(
                    if (capture.type == TransactionType.INCOME) {
                        R.string.pending_capture_type_income
                    } else {
                        R.string.pending_capture_type_spend
                    },
                ) + " · " + dateText,
                style = MaterialTheme.typography.labelMedium,
                color = if (capture.type == TransactionType.INCOME) colorIncome else colorExpense,
                modifier = Modifier.weight(1f),
            )
            CaptureStatusPill(capture.status)
        }
        Text(
            text = stringResource(
                R.string.pending_capture_evidence,
                capture.packageName,
                capture.fingerprint?.take(8)
                    ?: stringResource(R.string.capture_source_stat_unavailable),
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
        OutlinedTextField(
            shape = MaterialTheme.shapes.large,
            value = amountText,
            onValueChange = { amountText = it },
            label = { Text(stringResource(R.string.pending_capture_amount)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            singleLine = true,
        )
        OutlinedTextField(
            shape = MaterialTheme.shapes.large,
            value = merchantText,
            onValueChange = { merchantText = it },
            label = { Text(stringResource(R.string.pending_capture_merchant)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            singleLine = true,
        )
        if (accounts.isNotEmpty()) {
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
        mergeCandidate?.let { candidate ->
            MergePanel(
                candidate = candidate,
                currency = currency,
                onMerge = { onMerge(candidate.transaction, category, effectiveAccountId) },
                onKeepBoth = {
                    parsedAmount?.let {
                        onConfirm(it, merchantText, effectiveAccountId, category)
                    }
                },
                canKeepBoth = canConfirm,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            if (mergeCandidate == null) {
                Button(
                    onClick = {
                        parsedAmount?.let {
                            onConfirm(it, merchantText, effectiveAccountId, category)
                        }
                    },
                    enabled = canConfirm,
                ) {
                    Text(stringResource(R.string.pending_capture_confirm))
                }
            }
            TextButton(onClick = onDiscard) {
                Text(stringResource(R.string.pending_capture_discard))
            }
        }
    }
    }
}

/**
 * Duplicate/merge panel: the existing record wins on merge, "Keep both" runs the normal
 * confirm flow for the capture.
 */
@Composable
private fun MergePanel(
    candidate: CaptureMergeCandidate,
    currency: ExtendCurrency,
    onMerge: () -> Unit,
    onKeepBoth: () -> Unit,
    canKeepBoth: Boolean,
) {
    val context = LocalContext.current
    val dateText = remember(candidate.transaction.date) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(candidate.transaction.date)
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.pending_capture_merge_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(
                        R.string.pending_capture_merge_score,
                        (candidate.score * 100).toInt(),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = candidate.transaction.comment.ifBlank {
                    stringResource(R.string.pending_capture_merge_untitled)
                },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                text = numberFormat(context, candidate.transaction.value, currency) + " · " + dateText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onMerge) {
                    Text(stringResource(R.string.pending_capture_merge_action))
                }
                Button(onClick = onKeepBoth, enabled = canKeepBoth) {
                    Text(stringResource(R.string.pending_capture_keep_both))
                }
            }
        }
    }
}

@Composable
private fun ResolvedCaptureRow(
    capture: PendingCapture,
    currency: ExtendCurrency,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val dateText = remember(capture.detectedAt) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(capture.detectedAt)
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = featureCardShape,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = capture.merchant.ifBlank {
                        stringResource(R.string.pending_capture_merge_untitled)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = numberFormat(context, capture.amount, currency) + " · " + dateText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CaptureStatusPill(capture.status)
            }
            TextButton(onClick = onDelete) {
                Text(stringResource(R.string.pending_capture_delete))
            }
        }
    }
}
