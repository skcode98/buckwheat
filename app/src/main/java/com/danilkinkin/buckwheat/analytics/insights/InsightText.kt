package com.danilkinkin.buckwheat.analytics.insights

import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.danilkinkin.buckwheat.R
import java.math.BigDecimal
import java.math.RoundingMode

/** A fact worded for the screen: facts carry values, never text. */
data class InsightText(val title: String, val detail: String?)

@Composable
fun insightText(insight: Insight): InsightText = when (val f = insight.fact) {
    is InsightFact.BudgetOver -> InsightText(
        title = stringResource(R.string.insight_budget_over_title),
        detail = stringResource(R.string.insight_budget_over_detail, f.spent.money(), f.limit.money()),
    )

    is InsightFact.BudgetPace -> InsightText(
        title = stringResource(R.string.insight_budget_pace_title),
        detail = stringResource(
            R.string.insight_budget_pace_detail,
            f.projected.money(),
            f.perDayLeft.money(),
        ),
    )

    is InsightFact.BudgetsOnTrack -> InsightText(
        title = stringResource(R.string.insight_budgets_on_track_title),
        detail = null,
    )

    is InsightFact.BillsDue -> InsightText(
        title = stringResource(R.string.insight_bills_due_title, f.count),
        detail = stringResource(R.string.insight_bills_due_detail, f.total.money(), f.names.joinToString(", ")),
    )

    is InsightFact.SubscriptionPriceChange -> InsightText(
        title = stringResource(R.string.insight_subscription_price_title, f.name),
        detail = stringResource(
            R.string.insight_subscription_price_detail,
            f.actual.money(),
            f.expected.money(),
        ),
    )

    is InsightFact.CategorySpike -> InsightText(
        title = stringResource(R.string.insight_category_spike_title, f.category, f.percentAbove),
        detail = stringResource(R.string.insight_category_spike_detail, f.spent.money(), f.usual.money()),
    )

    is InsightFact.LargeTransaction -> InsightText(
        title = stringResource(
            R.string.insight_large_spend_title,
            f.comment.ifBlank { f.category ?: "" },
        ),
        detail = stringResource(
            R.string.insight_large_spend_detail,
            f.amount.money(),
            f.times,
            f.usual.money(),
        ),
    )

    is InsightFact.SavingsRate -> InsightText(
        title = if (f.percent < 0) {
            stringResource(R.string.insight_savings_negative_title)
        } else {
            stringResource(R.string.insight_savings_rate_title, f.percent)
        },
        detail = stringResource(R.string.insight_savings_rate_detail, f.saved.money(), f.income.money()),
    )

    is InsightFact.MoneyLasts -> InsightText(
        title = stringResource(R.string.insight_money_lasts_title, f.months.stripTrailingZeros().toPlainString()),
        detail = stringResource(R.string.insight_money_lasts_detail, f.balance.money(), f.monthlySpend.money()),
    )
}

private fun BigDecimal.money(): String =
    NumberDisplayConfig.displayAmount(setScale(2, RoundingMode.HALF_UP).toPlainString())
