package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.notifications.NotificationDetails
import com.danilkinkin.buckwheat.notifications.NotificationHero
import com.danilkinkin.buckwheat.notifications.NotificationRoute.Kind
import com.danilkinkin.buckwheat.notifications.NotificationRoute.Payload
import com.danilkinkin.buckwheat.notifications.iconRes
import com.danilkinkin.buckwheat.ui.RowIcon
import com.danilkinkin.buckwheat.util.numberFormat

// Same order as the switches below the preview. No intents, permission requests or scheduled work.
private val samples = listOf(
    Kind.DAILY_REMINDER, Kind.RECURRING_DUE, Kind.SPEND_DIGEST, Kind.OVERSPENDING,
    Kind.BUDGET_ALERT, Kind.ON_TRACK, Kind.PERIOD_FINISH, Kind.AUTO_EXPORT,
)

@Composable
internal fun NotificationSamples(currency: ExtendCurrency = ExtendCurrency.none()) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    var details by rememberSaveable { mutableStateOf(false) }
    val payload = sampleAlert(samples[index], currency)
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.preview_alerts), style = MaterialTheme.typography.titleMedium)
            var picking by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.alert_picker))
                }
                DropdownMenu(expanded = picking, onDismissRequest = { picking = false }) {
                    samples.forEachIndexed { position, kind ->
                        val alert = sampleAlert(kind, currency)
                        DropdownMenuItem(
                            text = { Text(alert.title) },
                            leadingIcon = { RowIcon(painterResource(kind.iconRes())) },
                            onClick = { index = position; picking = false },
                        )
                    }
                }
            }
            if (details) {
                NotificationHero(payload)
                NotificationDetails(payload.details)
                OutlinedButton(onClick = { details = false }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.preview_back))
                }
            } else {
                Text(stringResource(R.string.preview_note), style = MaterialTheme.typography.bodySmall)
                Surface(
                    onClick = { details = true },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RowIcon(painterResource(payload.kind.iconRes()))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.labelSmall)
                            Text(payload.title, style = MaterialTheme.typography.titleSmall)
                            Text(payload.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val previous = stringResource(R.string.preview_previous)
                val next = stringResource(R.string.preview_next)
                val position = stringResource(R.string.preview_index, index + 1, samples.size)
                val measure = rememberTextMeasurer()
                val buttonStyle = MaterialTheme.typography.labelLarge
                val indexStyle = MaterialTheme.typography.labelMedium
                val widest = maxOf(
                    measure.measure(previous, style = buttonStyle).size.width,
                    measure.measure(next, style = buttonStyle).size.width,
                )
                val textWidth = widest * 2 + measure.measure(position, style = indexStyle).size.width
                val compact = maxWidth < with(LocalDensity.current) { textWidth.toDp() } + 48.dp
                val goBack = { index = (index + samples.lastIndex) % samples.size }
                val goForward = { index = (index + 1) % samples.size }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    if (compact) {
                        IconButton(onClick = goBack) {
                            Icon(painterResource(R.drawable.ic_arrow_back), previous)
                        }
                    } else {
                        TextButton(onClick = goBack, modifier = Modifier.weight(1f)) {
                            Text(previous, style = buttonStyle)
                        }
                    }
                    Text(position, style = indexStyle)
                    if (compact) {
                        IconButton(onClick = goForward) {
                            Icon(painterResource(R.drawable.ic_arrow_forward), next)
                        }
                    } else {
                        TextButton(onClick = goForward, modifier = Modifier.weight(1f)) {
                            Text(next, style = buttonStyle)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun sampleAlert(kind: Kind, currency: ExtendCurrency): Payload {
    val context = LocalContext.current
    fun amount(value: Int) = numberFormat(context, value.toBigDecimal(), currency, mask = false).trim()
    fun text(id: Int, vararg args: Any) = context.getString(id, *args)
    fun sample(title: Int, body: String, vararg rows: Pair<Int, String>) =
        Payload(kind, text(title), body, rows.map { text(it.first) to it.second })
    val daily = R.string.notification_detail_daily_budget to amount(500)
    return when (kind) {
        Kind.DAILY_REMINDER -> sample(R.string.daily_reminder_notification_title,
            text(R.string.daily_reminder_left_text, amount(350)), daily,
            R.string.notification_detail_budget_used to amount(150))
        Kind.RECURRING_DUE -> sample(R.string.recurring_due_notification_title,
            text(R.string.preview_due, amount(650)), R.string.notification_detail_due_payments to "1",
            R.string.notification_detail_amount to amount(650))
        Kind.SPEND_DIGEST -> Payload(kind, text(R.string.spend_digest_weekly_title, amount(2100)),
            text(R.string.spend_digest_text, 12, amount(300)), listOf(
                text(R.string.notification_detail_transactions) to "12",
                text(R.string.notification_detail_daily_average) to amount(300)))
        Kind.OVERSPENDING -> sample(R.string.overspend_notify_title,
            text(R.string.overspend_notify_text, amount(75), daily.second), daily,
            R.string.notification_detail_amount_over to amount(75))
        Kind.BUDGET_ALERT -> sample(R.string.budget_alert_near_title,
            text(R.string.budget_alert_near_text, 80, amount(10000)),
            R.string.notification_detail_budget to amount(10000),
            R.string.notification_detail_budget_used to amount(8000))
        Kind.ON_TRACK -> sample(R.string.on_track_alert_notification_title,
            text(R.string.on_track_alert_notification_text, amount(575), daily.second), daily,
            R.string.notification_detail_projected to amount(575))
        Kind.PERIOD_FINISH -> sample(R.string.period_finish_notify_title,
            text(R.string.period_finish_notify_text, amount(250)),
            R.string.notification_detail_budget to amount(10000),
            R.string.notification_detail_budget_used to amount(9750))
        Kind.AUTO_EXPORT -> sample(R.string.auto_export_notify_title,
            text(R.string.auto_export_notify_text, text(R.string.preview_filename)),
            R.string.notification_detail_file to "${text(R.string.preview_filename)}.csv")
        else -> error("Missing notification sample: $kind")
    }
}
