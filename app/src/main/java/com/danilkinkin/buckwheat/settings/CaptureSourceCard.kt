package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.base.CheckedRow
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.di.CAPTURE_RETENTION_OPTIONS_DAYS
import com.danilkinkin.buckwheat.ui.BuckwheatTheme

/**
 * Stat pill values for the capture source card.
 *
 * [merged] and [discarded] stay null until the capture review statuses are available, so the
 * card shows the "not tracked yet" placeholder instead of inventing numbers.
 */
data class CaptureStats(
    val parsed: Int,
    val merged: Int? = null,
    val discarded: Int? = null,
)

fun captureStats(parsed: Int, merged: Int? = null, discarded: Int? = null): CaptureStats =
    CaptureStats(
        parsed = parsed.coerceAtLeast(0),
        merged = merged?.takeIf { it >= 0 },
        discarded = discarded?.takeIf { it >= 0 },
    )

/** Label for one stat pill; null means the count is not tracked yet. */
fun captureStatLabel(count: Int?): String? = count?.takeIf { it >= 0 }?.toString()

/**
 * Source card for notification capture (F17): who the data comes from, what was parsed,
 * and the access actions. Purely presentational - the host owns the listener/toggle state.
 */
@Composable
fun CaptureSourceCard(
    listenerEnabled: Boolean,
    autoCaptureEnabled: Boolean,
    pendingCount: Int,
    onConnect: () -> Unit,
    onRecheck: () -> Unit,
    onInspect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    // TODO(F15): merged/discarded become real counts once the review statuses land
    // (CaptureStatus.MERGED / DISMISSED). Until then only the parsed count is known.
    val stats = captureStats(parsed = pendingCount)
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            TextRow(
                icon = painterResource(R.drawable.ic_notifications),
                iconTint = if (listenerEnabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                },
                text = stringResource(R.string.capture_source_title),
                description = stringResource(
                    if (listenerEnabled) {
                        R.string.notification_auto_capture_listener_on
                    } else {
                        R.string.notification_auto_capture_listener_off
                    },
                ),
            )
            CaptureStatPills(stats)
            if (!listenerEnabled) {
                ButtonRow(
                    icon = painterResource(R.drawable.ic_settings),
                    text = stringResource(R.string.capture_source_connect),
                    onClick = onConnect,
                )
            }
            ButtonRow(
                icon = painterResource(R.drawable.ic_autorenew),
                text = stringResource(R.string.capture_source_recheck),
                onClick = onRecheck,
            )
            ButtonRow(
                icon = painterResource(R.drawable.ic_arrow_right),
                text = stringResource(R.string.capture_source_inspect),
                onClick = onInspect,
            )
            if (autoCaptureEnabled) {
                ButtonRow(
                    icon = painterResource(R.drawable.ic_close),
                    text = stringResource(R.string.capture_source_disconnect),
                    onClick = onDisconnect,
                )
            }
        }
    }
}

@Composable
private fun CaptureStatPills(stats: CaptureStats) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatPill(
            modifier = Modifier.weight(1f),
            label = stringResource(R.string.capture_source_stats_parsed),
            value = captureStatLabel(stats.parsed),
        )
        StatPill(
            modifier = Modifier.weight(1f),
            label = stringResource(R.string.capture_source_stats_merged),
            value = captureStatLabel(stats.merged),
        )
        StatPill(
            modifier = Modifier.weight(1f),
            label = stringResource(R.string.capture_source_stats_discarded),
            value = captureStatLabel(stats.discarded),
        )
    }
}

@Composable
private fun StatPill(
    label: String,
    value: String?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value ?: stringResource(R.string.capture_source_stat_unavailable),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Retention row (F17): how long capture history is kept. The value drives
 * [com.danilkinkin.buckwheat.capture.PendingCapturesViewModel] cleanup.
 */
@Composable
fun CaptureRetentionSetting(
    retentionDays: Int,
    onRetentionChange: (Int) -> Unit,
) {
    var showPicker by remember { mutableStateOf(false) }
    TextRow(
        icon = painterResource(R.drawable.ic_clock),
        text = stringResource(R.string.capture_retention_title),
        endCaption = pluralStringResource(R.plurals.days_count, retentionDays, retentionDays),
        endIcon = painterResource(R.drawable.ic_arrow_right),
        modifier = Modifier.clickable { showPicker = true },
    )
    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text(stringResource(R.string.capture_retention_dialog_title)) },
            text = {
                Column {
                    CAPTURE_RETENTION_OPTIONS_DAYS.forEach { days ->
                        CheckedRow(
                            checked = retentionDays == days,
                            onValueChange = {
                                onRetentionChange(days)
                                showPicker = false
                            },
                            text = pluralStringResource(R.plurals.days_count, days, days),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Preview
@Composable
private fun PreviewCaptureSourceCard() {
    BuckwheatTheme {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CaptureSourceCard(
                listenerEnabled = true,
                autoCaptureEnabled = true,
                pendingCount = 3,
                onConnect = {},
                onRecheck = {},
                onInspect = {},
                onDisconnect = {},
            )
            CaptureRetentionSetting(retentionDays = 30, onRetentionChange = {})
        }
    }
}
