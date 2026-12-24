package com.danilkinkin.buckwheat.capture

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.base.SectionTitle
import com.danilkinkin.buckwheat.data.entities.CaptureRejection
import com.danilkinkin.buckwheat.data.entities.PendingCapture
import com.danilkinkin.buckwheat.ui.featureCardShape
import java.text.DateFormat

const val CAPTURE_LOG_SHEET = "capture_log"

/**
 * Metadata-only capture log (F3/F15): rejected notifications (package, reason, time) and
 * resolved captures. No notification text ever reaches this screen because none is stored.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureLogSheet(
    viewModel: PendingCapturesViewModel = hiltViewModel(),
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val captures by viewModel.captures.collectAsStateWithLifecycle()
    val rejections by viewModel.rejections.collectAsStateWithLifecycle()
    val resolvedCaptures = remember(captures) {
        captures.filter { CaptureDedupPolicy.isTerminal(it.status) }
    }
    var filter by remember { mutableStateOf(CaptureLogFilter.ALL) }
    val showRejections = filter != CaptureLogFilter.RESOLVED
    val showResolved = filter != CaptureLogFilter.REJECTED

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.capture_log_title))
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = navigationBarHeight),
            ) {
                Text(
                    text = stringResource(R.string.capture_log_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CaptureLogFilter.entries.forEach { entry ->
                        FilterChip(
                            selected = filter == entry,
                            onClick = { filter = entry },
                            label = { Text(stringResource(entry.labelRes())) },
                        )
                    }
                }
                if (showRejections) {
                    SectionTitle(
                        stringResource(R.string.capture_log_rejections_title),
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                    )
                    if (rejections.isEmpty()) {
                        EmptyLine(stringResource(R.string.capture_log_rejections_empty))
                    } else {
                        rejections.forEach { rejection ->
                            key(rejection.id) {
                                RejectionRow(
                                    rejection = rejection,
                                    onDismiss = { viewModel.dismissRejection(rejection) },
                                    onDelete = { viewModel.deleteRejection(rejection) },
                                )
                            }
                        }
                    }
                }
                if (showResolved) {
                    SectionTitle(
                        stringResource(R.string.capture_log_resolved_title),
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                    )
                    if (resolvedCaptures.isEmpty()) {
                        EmptyLine(stringResource(R.string.capture_log_resolved_empty))
                    } else {
                        resolvedCaptures.forEach { capture ->
                            key(capture.id) {
                                ResolvedLogRow(
                                    capture = capture,
                                    onDelete = { viewModel.deleteCapture(capture) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun CaptureLogFilter.labelRes(): Int = when (this) {
    CaptureLogFilter.ALL -> R.string.capture_log_filter_all
    CaptureLogFilter.REJECTED -> R.string.capture_log_filter_rejected
    CaptureLogFilter.RESOLVED -> R.string.capture_log_filter_resolved
}

@Composable
private fun EmptyLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

@Composable
private fun RejectionRow(
    rejection: CaptureRejection,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
) {
    val dateText = remember(rejection.detectedAt) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(rejection.detectedAt)
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = featureCardShape,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(
                text = CaptureSourcePolicy.displayAlias(rejection.packageName),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReasonPill(rejection.reason)
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                if (rejection.resolvedAt == null) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.capture_log_dismiss))
                    }
                }
                TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.capture_log_delete))
                }
            }
        }
    }
}

@Composable
private fun ReasonPill(reason: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = stringResource(reasonLabelRes(reason)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/**
 * Parser reason names are coarse buckets stored as plain strings (never text). Unknown
 * values, including the never-persisted OTP bucket, fall back to a neutral label.
 */
private fun reasonLabelRes(reason: String): Int = when (reason) {
    "FAILED" -> R.string.capture_reason_failed
    "REQUEST" -> R.string.capture_reason_request
    "FUTURE" -> R.string.capture_reason_future
    "STATEMENT" -> R.string.capture_reason_statement
    "PROMO" -> R.string.capture_reason_promo
    "MANDATE" -> R.string.capture_reason_mandate
    "BALANCE_ONLY" -> R.string.capture_reason_balance_only
    "NO_AMOUNT" -> R.string.capture_reason_no_amount
    "NO_DIRECTION" -> R.string.capture_reason_no_direction
    "UNKNOWN_SOURCE" -> R.string.capture_reason_unknown_source
    else -> R.string.capture_reason_other
}

@Composable
private fun ResolvedLogRow(
    capture: PendingCapture,
    onDelete: () -> Unit,
) {
    val dateText = remember(capture.detectedAt) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(capture.detectedAt)
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = featureCardShape,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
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
                    text = capture.amount.toPlainString() + " · " + dateText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.padding(top = 4.dp)) {
                    CaptureStatusPill(capture.status)
                }
            }
            TextButton(onClick = onDelete) {
                Text(stringResource(R.string.capture_log_delete))
            }
        }
    }
}
