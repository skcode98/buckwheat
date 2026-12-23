package com.danilkinkin.buckwheat.notifications

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.agent.settings.AGENT_CHAT_SHEET
import com.danilkinkin.buckwheat.agent.settings.LOCAL_AI_SETTINGS_SHEET
import com.danilkinkin.buckwheat.analytics.ANALYTICS_SHEET
import com.danilkinkin.buckwheat.base.BottomSheetWrapper
import com.danilkinkin.buckwheat.base.Divider
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.ModalBottomSheetValue
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.base.rememberModalBottomSheetState
import com.danilkinkin.buckwheat.capture.PENDING_CAPTURES_SHEET
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.patterns.PATTERN_INSIGHTS_SHEET
import com.danilkinkin.buckwheat.settings.CATEGORY_CAPS_SHEET
import com.danilkinkin.buckwheat.settings.GOALS_SHEET
import com.danilkinkin.buckwheat.settings.NOTIFICATIONS_SHEET
import com.danilkinkin.buckwheat.settings.RECURRING_PAYMENTS_SHEET
import com.danilkinkin.buckwheat.wallet.WALLET_SHEET

const val NOTIFICATION_DETAIL_SHEET = "notificationDetail"

// Registers the notification detail sheet next to BottomSheets. BottomSheets.kt holds
// every other sheet as an inline sibling wrapper, but it is a shared file owned by
// other work right now, so this feature brings its own wrapper and is mounted from
// MainScreen inside the same Box: the stack order in AppViewModel still decides
// z-order and Back, exactly like the inline sheets.
@OptIn(ExperimentalMaterialApi::class)
@Composable
fun NotificationDetailHost(appViewModel: AppViewModel) {
    val sheetState = rememberModalBottomSheetState(
        initialValue = ModalBottomSheetValue.Hidden,
        skipHalfExpanded = true,
    )
    BottomSheetWrapper(
        name = NOTIFICATION_DETAIL_SHEET,
        appViewModel = appViewModel,
        state = sheetState,
    ) { state ->
        val payload = state.args["payload"] as? NotificationRoute.Payload
        if (payload != null) {
            NotificationDetailSheet(payload = payload, appViewModel = appViewModel)
        }
    }
}

@Composable
private fun NotificationDetailSheet(
    payload: NotificationRoute.Payload,
    appViewModel: AppViewModel,
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val navigationBarHeight = max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    Surface(
        modifier = Modifier.padding(top = localBottomSheetScrollState.topPadding),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column {
            SheetHeading(stringResource(R.string.notification_detail_heading))
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = navigationBarHeight),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                item {
                    NotificationHero(payload)
                    Spacer(Modifier.height(20.dp))
                }
                if (payload.details.isNotEmpty()) {
                    item {
                        NotificationDetails(payload.details)
                        Spacer(Modifier.height(20.dp))
                    }
                }
                item {
                    NotificationActions(payload = payload, appViewModel = appViewModel)
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun NotificationHero(payload: NotificationRoute.Payload) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(payload.kind.iconRes()),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = payload.title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        if (payload.text.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = payload.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun NotificationDetails(details: List<Pair<String, String>>) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
        ) {
            details.forEachIndexed { index, (label, value) ->
                if (index > 0) Divider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = value,
                        style = MaterialTheme.typography.titleSmall,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1.2f),
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationActions(
    payload: NotificationRoute.Payload,
    appViewModel: AppViewModel,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        payload.actionSheet?.let { sheet ->
            Button(
                onClick = { appViewModel.openSheet(PathState(sheet)) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(actionLabelRes(sheet)))
            }
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(
            onClick = { appViewModel.openSheet(PathState(NOTIFICATIONS_SHEET)) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.notification_detail_action_settings))
        }
        TextButton(
            onClick = { appViewModel.closeSheet(NOTIFICATION_DETAIL_SHEET) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.notification_detail_done))
        }
    }
}

@StringRes
private fun actionLabelRes(sheet: String): Int = when (sheet) {
    ANALYTICS_SHEET -> R.string.notification_action_analytics
    WALLET_SHEET -> R.string.notification_action_wallet
    RECURRING_PAYMENTS_SHEET -> R.string.notification_action_recurring
    GOALS_SHEET -> R.string.notification_action_goals
    CATEGORY_CAPS_SHEET -> R.string.notification_action_category_caps
    PENDING_CAPTURES_SHEET -> R.string.notification_action_capture
    AGENT_CHAT_SHEET -> R.string.notification_action_chat
    LOCAL_AI_SETTINGS_SHEET -> R.string.notification_action_local_ai
    PATTERN_INSIGHTS_SHEET -> R.string.notification_action_insights
    else -> R.string.notification_action_generic
}

@DrawableRes
private fun NotificationRoute.Kind.iconRes(): Int = when (this) {
    NotificationRoute.Kind.OVERSPENDING -> R.drawable.ic_priority_high
    NotificationRoute.Kind.DAILY_REMINDER -> R.drawable.ic_clock
    NotificationRoute.Kind.ON_TRACK -> R.drawable.ic_analytics
    NotificationRoute.Kind.RECURRING_DUE -> R.drawable.ic_autorenew
    NotificationRoute.Kind.GOAL_PROGRESS -> R.drawable.ic_contribute
    NotificationRoute.Kind.CATEGORY_CAP -> R.drawable.ic_label
    NotificationRoute.Kind.BUDGET_ALERT -> R.drawable.ic_balance_wallet
    NotificationRoute.Kind.SPEND_DIGEST -> R.drawable.ic_receipt
    NotificationRoute.Kind.PERIOD_FINISH -> R.drawable.ic_calendar
    NotificationRoute.Kind.AUTO_EXPORT -> R.drawable.ic_file_upload
    NotificationRoute.Kind.PENDING_CAPTURE -> R.drawable.ic_money
    NotificationRoute.Kind.AI_RESULT -> R.drawable.ic_analytics
    NotificationRoute.Kind.AI_INSIGHT -> R.drawable.ic_analytics
    NotificationRoute.Kind.MODEL_DOWNLOAD -> R.drawable.ic_file_download
    NotificationRoute.Kind.VOICE_RESULT -> R.drawable.ic_mic
    NotificationRoute.Kind.GENERIC -> R.drawable.ic_notifications
}
