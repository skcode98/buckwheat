package com.danilkinkin.buckwheat.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.analytics.SafeToSpend
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.budget.isBudgetPaused
import com.danilkinkin.buckwheat.settings.RecurringPaymentsViewModel
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.toLocalDate
import java.time.LocalDate

// Compact "Safe today ₹X" label that lives INSIDE the date/time pill row (left side),
// sharing its vertical space instead of taking a full-width row of its own in the
// editor column. Hidden until a budget exists.
@Composable
fun SafeTodayText(
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    recurringViewModel: RecurringPaymentsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val budget by spendsViewModel.budget.collectAsStateWithLifecycle()
    val periodSpent by spendsViewModel.periodSpent.collectAsStateWithLifecycle()
    val spentToday by spendsViewModel.spentFromDailyBudget.collectAsStateWithLifecycle()
    val finishDate by spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()
    val actualEnd by spendsViewModel.finishPeriodActualDate.collectAsStateWithLifecycle()
    val startDate by spendsViewModel.startPeriodDate.collectAsStateWithLifecycle()
    val budgetCurrency by spendsViewModel.budgetCurrency.collectAsStateWithLifecycle()
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle(
        com.danilkinkin.buckwheat.data.ExtendCurrency.none(),
    )
    val templates by recurringViewModel.templates.collectAsStateWithLifecycle()

    if (budget <= java.math.BigDecimal.ZERO) return

    val today = LocalDate.now()
    val finish = finishDate?.toLocalDate() ?: return
    if (finish < today || startDate.toLocalDate() > today || actualEnd?.after(java.util.Date()) == false ||
        isBudgetPaused(budgetCurrency, currency.value)) return
    val upcoming = SafeToSpend.upcomingRecurringTotal(templates, today, periodFinish = finish)
    val result = SafeToSpend.calculate(
        budget = budget,
        periodSpent = periodSpent,
        spentToday = spentToday,
        upcomingRecurringTotal = upcoming,
        today = today,
        periodFinish = finish,
    )

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = CircleShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            text = "${stringResource(R.string.safe_to_spend_label)} ${numberFormat(context, result.safeToday, currency)}",
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}
