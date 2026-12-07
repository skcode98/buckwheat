package com.danilkinkin.buckwheat.editor

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.analytics.SafeToSpend
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.settings.RecurringPaymentsViewModel
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.toLocalDate
import java.time.LocalDate

// Slim "Safe today" line under the date pill: what can still be spent today after
// reserving for recurring payments due this week. Hidden until a budget exists.
@Composable
fun SafeToSpendRow(
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    recurringViewModel: RecurringPaymentsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val budget by spendsViewModel.budget.collectAsStateWithLifecycle()
    val periodSpent by spendsViewModel.periodSpent.collectAsStateWithLifecycle()
    val spentToday by spendsViewModel.spentFromDailyBudget.collectAsStateWithLifecycle()
    val finishDate by spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle(
        com.danilkinkin.buckwheat.data.ExtendCurrency.none(),
    )
    val templates by recurringViewModel.templates.collectAsStateWithLifecycle()

    if (budget <= java.math.BigDecimal.ZERO) return

    val today = LocalDate.now()
    val upcoming = SafeToSpend.upcomingRecurringTotal(templates, today)
    val result = SafeToSpend.calculate(
        budget = budget,
        periodSpent = periodSpent,
        spentToday = spentToday,
        upcomingRecurringTotal = upcoming,
        today = today,
        periodFinish = finishDate?.toLocalDate() ?: today,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.safe_to_spend_label),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = numberFormat(context, result.safeToday, currency),
            style = MaterialTheme.typography.titleSmall,
        )
    }
}
