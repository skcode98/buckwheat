package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.base.SheetHeading

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.danilkinkin.buckwheat.data.ExtendCurrency
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState

const val NOTIFICATIONS_SHEET = "notifications"

@Composable
fun NotificationsSheet(currency: ExtendCurrency = ExtendCurrency.none()) {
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
                NotificationSamples(currency)
                AlertHeading(R.string.preview_reminders)
                DailyBudgetReminderSetting()
                RecurringPaymentAlertSetting()
                SpendDigestSetting()
                AlertHeading(R.string.preview_warnings)
                OverspendNotificationSetting()
                BudgetAlertSetting()
                OnTrackAlertSetting()
                AlertHeading(R.string.preview_period)
                PeriodFinishSetting()
                AutoExportSetting()
            }
        }
    }
}

@Composable
private fun AlertHeading(title: Int) {
    Text(
        stringResource(title),
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, end = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
    )
}
