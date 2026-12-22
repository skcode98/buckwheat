package com.danilkinkin.buckwheat.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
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

// App info hosts the "Allow restricted settings" overflow action that Android 13+
// requires before a sideloaded app can be granted notification access.
internal fun openAppInfoSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:${context.packageName}"))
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
    val lifecycleOwner = LocalLifecycleOwner.current
    var listenerEnabled by remember { mutableStateOf(isNotificationListenerEnabled(context)) }

    // Granting access happens in system Settings, so re-read the listener state
    // whenever the app comes back to the foreground instead of only once.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerEnabled = isNotificationListenerEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
            if (!listenerEnabled) {
                NotificationAccessHelp()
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
            if (!listenerEnabled) {
                TextRow(
                    icon = painterResource(R.drawable.ic_arrow_right),
                    text = stringResource(R.string.notification_auto_capture_open_app_info),
                    modifier = Modifier.clickable { openAppInfoSettings(context) },
                )
            }
        },
    )
}

// Short numbered walkthrough shown while notification access is missing: the
// normal path, the Android 13+ "restricted settings" detour for sideloaded
// builds, and the fact that the status refreshes on return.
@Composable
private fun NotificationAccessHelp() {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.notification_access_help_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(R.string.notification_access_help_step_open),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Text(
                    text = stringResource(R.string.notification_access_help_step_restricted),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                text = stringResource(R.string.notification_access_help_step_return),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
