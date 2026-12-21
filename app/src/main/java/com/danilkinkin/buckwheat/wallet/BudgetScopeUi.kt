package com.danilkinkin.buckwheat.wallet

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_CUSTOM
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_DAILY
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_MONTHLY
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_WEEKLY
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_YEARLY
import com.danilkinkin.buckwheat.data.budget.parseAccountIds

@Composable
fun periodTypeLabel(periodType: String): String? = when (periodType) {
    PERIOD_TYPE_DAILY -> stringResource(R.string.budget_preset_daily)
    PERIOD_TYPE_WEEKLY -> stringResource(R.string.budget_preset_weekly)
    PERIOD_TYPE_MONTHLY -> stringResource(R.string.budget_preset_monthly)
    PERIOD_TYPE_YEARLY -> stringResource(R.string.budget_preset_yearly)
    PERIOD_TYPE_CUSTOM -> null
    else -> null
}

// Compact "Monthly · 2 accounts" line for the wallet summary and past-period cards.
// Null when the plan is the legacy default (custom range, all accounts).
@Composable
fun budgetScopeLabel(periodType: String, accountIds: String): String? {
    val typeLabel = periodTypeLabel(periodType)
    val accountCount = parseAccountIds(accountIds).size
    val accountsLabel = if (accountCount > 0) {
        pluralStringResource(R.plurals.budget_scope_accounts_selected, accountCount, accountCount)
    } else {
        null
    }
    return listOfNotNull(typeLabel, accountsLabel)
        .takeIf { it.isNotEmpty() }
        ?.joinToString(" · ")
}
