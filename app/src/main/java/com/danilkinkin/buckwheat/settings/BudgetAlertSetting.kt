package com.danilkinkin.buckwheat.settings

import androidx.compose.runtime.Composable
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.di.budgetAlertsEnabledStoreKey

@Composable
fun BudgetAlertSetting() {
    NotificationToggleSetting(
        iconRes = R.drawable.ic_notifications,
        titleRes = R.string.budget_alerts_setting_title,
        enabledKey = budgetAlertsEnabledStoreKey,
    )
}
