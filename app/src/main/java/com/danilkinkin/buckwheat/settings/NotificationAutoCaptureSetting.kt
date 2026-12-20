package com.danilkinkin.buckwheat.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.di.notificationAutoCaptureEnabledStoreKey

internal fun isNotificationListenerEnabled(context: Context): Boolean {
    val enabled = Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners",
    ) ?: return false
    return enabled.split(":").any { flat ->
        ComponentName.unflattenFromString(flat)?.packageName == context.packageName
    }
}

internal fun openNotificationListenerSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/**
 * Central control for notification auto-capture. One toggle (written by
 * [NotificationToggleSetting]) gates everything: the listener checks it before
 * extracting any notification text, and the ingestor re-checks it before parsing.
 * No SMS permission is requested — Google Play restricts RECEIVE_SMS, so bank
 * alerts are captured from notifications only (no Play declaration risk).
 *
 * [onOpenLog] links the capture log; the source card in Settings hosts the same entry.
 */
@Composable
fun NotificationAutoCaptureSetting(onOpenLog: (() -> Unit)? = null) {
    val context = LocalContext.current
    var listenerEnabled by remember { mutableStateOf(isNotificationListenerEnabled(context)) }

    LaunchedEffect(Unit) {
        listenerEnabled = isNotificationListenerEnabled(context)
    }

    NotificationToggleSetting(
        iconRes = R.drawable.ic_notifications,
        titleRes = R.string.notification_auto_capture_title,
        enabledKey = notificationAutoCaptureEnabledStoreKey,
        extraContent = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            ) {
                Text(
                    text = stringResource(
                        if (listenerEnabled) {
                            R.string.notification_auto_capture_listener_on
                        } else {
                            R.string.notification_auto_capture_listener_off
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (listenerEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
                Text(
                    text = stringResource(R.string.notification_auto_capture_disclaimer),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (onOpenLog != null) {
                TextRow(
                    icon = painterResource(R.drawable.ic_arrow_right),
                    text = stringResource(R.string.notification_auto_capture_open_log),
                    modifier = Modifier.clickable { onOpenLog?.invoke() },
                )
            }
            TextRow(
                icon = painterResource(R.drawable.ic_arrow_right),
                text = stringResource(R.string.notification_auto_capture_open_system),
                modifier = Modifier.clickable { openNotificationListenerSettings(context) },
            )
        },
    )
}
