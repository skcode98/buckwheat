package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.base.SheetHeading

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState

const val NOTIFICATIONS_SHEET = "notifications"

@Composable
fun NotificationsSheet() {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.notifications_title))
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = navigationBarHeight),
            ) {
                DailyBudgetReminderSetting()
                RecurringPaymentAlertSetting()
                SpendDigestSetting()
                OverspendNotificationSetting()
                BudgetAlertSetting()
                OnTrackAlertSetting()
                PeriodFinishSetting()
                AutoExportSetting()
                // Notification auto-capture lives only in Settings > Auto-capture
                // (single central Play-safe toggle, off by default).
            }
        }
    }
}
