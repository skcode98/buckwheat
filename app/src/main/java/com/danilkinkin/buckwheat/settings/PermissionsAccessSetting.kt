package com.danilkinkin.buckwheat.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.util.findActivity

private fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

private fun openAppNotificationSettings(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: Exception) {
        openAppInfoSettings(context)
    }
}

private fun openOverlaySettings(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                .setData(android.net.Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: Exception) {
        openAppInfoSettings(context)
    }
}

// One place that shows every access the app can request and why, with the
// guideline-correct action: request a runtime permission only when the user asks,
// or deep-link to system settings when it is already granted or permanently
// denied. Nothing is requested when the app starts.
@Composable
fun PermissionsAccessSetting() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = context.findActivity()
    val notificationsSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    var notificationsGranted by remember {
        mutableStateOf(!notificationsSupported || hasPermission(context, Manifest.permission.POST_NOTIFICATIONS))
    }
    var microphoneGranted by remember {
        mutableStateOf(hasPermission(context, Manifest.permission.RECORD_AUDIO))
    }
    var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var listenerEnabled by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    var notificationsRequested by rememberSaveable { mutableStateOf(false) }
    var microphoneRequested by rememberSaveable { mutableStateOf(false) }

    fun refresh() {
        notificationsGranted = !notificationsSupported ||
            hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        microphoneGranted = hasPermission(context, Manifest.permission.RECORD_AUDIO)
        overlayGranted = Settings.canDrawOverlays(context)
        listenerEnabled = isNotificationListenerEnabled(context)
    }

    // Most of these are granted outside the app, so re-read every status when
    // the user comes back instead of only once at composition.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> notificationsGranted = granted }

    val microphoneLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> microphoneGranted = granted }

    val notificationsBlocked = notificationsSupported && !notificationsGranted &&
        notificationsRequested && activity != null &&
        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
    val microphoneBlocked = !microphoneGranted && microphoneRequested && activity != null &&
        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)

    if (notificationsSupported) {
        ButtonRow(
            icon = painterResource(R.drawable.ic_notifications),
            text = stringResource(R.string.permission_notifications_title),
            description = stringResource(R.string.permission_notifications_desc),
            endCaption = stringResource(
                when {
                    notificationsGranted -> R.string.permission_status_on
                    notificationsBlocked -> R.string.permission_status_blocked
                    else -> R.string.permission_status_off
                },
            ),
            endIcon = painterResource(R.drawable.ic_arrow_right),
            onClick = {
                when {
                    notificationsGranted -> openAppNotificationSettings(context)
                    notificationsBlocked -> openAppInfoSettings(context)
                    else -> {
                        notificationsRequested = true
                        notificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            },
        )
    }

    ButtonRow(
        icon = painterResource(R.drawable.ic_mic),
        text = stringResource(R.string.permission_microphone_title),
        description = stringResource(R.string.permission_microphone_desc),
        endCaption = stringResource(
            when {
                microphoneGranted -> R.string.permission_status_on
                microphoneBlocked -> R.string.permission_status_blocked
                else -> R.string.permission_status_off
            },
        ),
        endIcon = painterResource(R.drawable.ic_arrow_right),
        onClick = {
            when {
                microphoneGranted -> openAppInfoSettings(context)
                microphoneBlocked -> openAppInfoSettings(context)
                else -> {
                    microphoneRequested = true
                    microphoneLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        },
    )

    ButtonRow(
        icon = painterResource(R.drawable.ic_widgets),
        text = stringResource(R.string.permission_overlay_title),
        description = stringResource(R.string.permission_overlay_desc),
        endCaption = stringResource(
            if (overlayGranted) R.string.permission_status_on else R.string.permission_status_off,
        ),
        endIcon = painterResource(R.drawable.ic_arrow_right),
        onClick = { openOverlaySettings(context) },
    )

    ButtonRow(
        icon = painterResource(R.drawable.ic_notifications),
        text = stringResource(R.string.permission_notification_access_title),
        description = stringResource(R.string.permission_notification_access_desc),
        endCaption = stringResource(
            if (listenerEnabled) R.string.permission_status_on else R.string.permission_status_off,
        ),
        endIcon = painterResource(R.drawable.ic_arrow_right),
        onClick = { openNotificationListenerSettings(context) },
    )

    if (!listenerEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        TextRow(
            icon = painterResource(R.drawable.ic_settings),
            text = stringResource(R.string.permission_restricted_hint),
            modifier = Modifier.clickable { openAppInfoSettings(context) },
        )
    }
}
