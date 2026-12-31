package com.danilkinkin.buckwheat.home

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.analytics.*
import com.danilkinkin.buckwheat.analytics.categoriesChart.CategoriesChartCard
import com.danilkinkin.buckwheat.analytics.categoriesChart.SpendCategoriesCard
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.patterns.PATTERN_INSIGHTS_SHEET
import com.danilkinkin.buckwheat.screenshotimport.SCREENSHOT_IMPORT_SHEET
import com.danilkinkin.buckwheat.settings.*
import com.danilkinkin.buckwheat.statementimport.STATEMENT_IMPORT_SHEET
import com.danilkinkin.buckwheat.util.toLocalDate
import com.danilkinkin.buckwheat.wallet.FORECAST_SHEET
import com.danilkinkin.buckwheat.wallet.WALLET_SHEET
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Date

@Composable
internal fun PeriodHighlights(summary: SpendingSummary, money: (BigDecimal) -> String) {
    val count = summary.expenses.size
    val average = if (count == 0) BigDecimal.ZERO else
        summary.total.divide(count.toBigDecimal(), 2, RoundingMode.HALF_UP)
    val largest = remember(summary) { summary.expenses.maxOfOrNull { it.value } ?: BigDecimal.ZERO }
    val type = MaterialTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(pluralStringResource(R.plurals.hero_spends_count, count, count), style = type.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((label, amount) in listOf(R.string.dashboard_average to average, R.string.dashboard_largest to largest)) {
                Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.secondaryContainer) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(label), style = type.labelLarge)
                        Text(money(amount), style = type.titleLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun DashboardCharts(
    spends: SpendsViewModel,
    app: AppViewModel,
    expenses: List<Transaction>,
    categoriesEnabled: Boolean = dashboardOption(DashboardOption.Categories),
    trendsEnabled: Boolean = dashboardOption(DashboardOption.Trends),
) {
    val currency by spends.currency.collectAsStateWithLifecycle()
    if (categoriesEnabled) {
        val caps by hiltViewModel<CategoryCapsViewModel>().caps.collectAsStateWithLifecycle()
        val categories by hiltViewModel<CategoriesManagementViewModel>().allCategories.collectAsStateWithLifecycle()
        SpendCategoriesCard(Modifier.fillMaxWidth(), expenses, currency,
            categoryEmojis = remember(categories) { categories.associate { it.name to it.emoji } },
            caps = caps, onCategoryClick = { key ->
                app.openSheet(PathState(CATEGORY_HISTORY_SHEET, mapOf("onlyCategoryKey" to key, "budgetOnly" to true)))
            })
        CategoriesChartCard(modifier = Modifier.fillMaxWidth(), spends = expenses, currency = currency)
    }
    if (trendsEnabled) {
        val start by spends.startPeriodDate.collectAsStateWithLifecycle()
        val end by spends.finishPeriodDate.collectAsStateWithLifecycle()
        val actual by spends.finishPeriodActualDate.collectAsStateWithLifecycle()
        val periods by spends.budgetPeriods.collectAsStateWithLifecycle()
        val scope by spends.budgetScope.collectAsStateWithLifecycle()
        val previous = remember(periods, scope, currency, start) {
            comparablePeriods(periods, scope, currency.value.orEmpty()).filter {
                effectiveFinishDate(it).toLocalDate() <= start.toLocalDate()
            }
        }
        val observed = listOfNotNull(Date(), end, actual).min()
        if (observed.toLocalDate() >= start.toLocalDate()) {
            SpendsTrendCard(Modifier.fillMaxWidth(), expenses, start, end ?: observed, currency,
                previous, observedThrough = observed)
            SpendsWeekdayCard(Modifier.fillMaxWidth(), expenses, start, observed, currency)
        }
    }
}

@Composable
internal fun FeatureDirectory(app: AppViewModel, spends: SpendsViewModel, onOpenTools: () -> Unit = {}) {
    val multi by spends.multiAccountEnabled.collectAsStateWithLifecycle()
    Text(stringResource(R.string.dashboard_tools), style = MaterialTheme.typography.titleLarge)
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
        ButtonRow(
            text = stringResource(R.string.tools_tools_title),
            description = stringResource(R.string.tools_tools_subtitle),
            onClick = onOpenTools,
        )
    }
    val groups = listOf(
        buildList {
            add(R.string.wallet_title to WALLET_SHEET)
            add(R.string.forecast_title to FORECAST_SHEET)
            add(R.string.category_caps_title to CATEGORY_CAPS_SHEET)
            add(R.string.recurring_payments_title to RECURRING_PAYMENTS_SHEET)
            add(R.string.goals_title to GOALS_SHEET)
            if (multi) add(R.string.accounts_title to ACCOUNTS_SHEET)
        },
        listOf(
            R.string.patterns_title to PATTERN_INSIGHTS_SHEET,
            R.string.search_history_title to SEARCH_HISTORY_SHEET,
            R.string.past_periods_title to PAST_PERIODS_SHEET,
            R.string.categories_management_title to CATEGORIES_MANAGEMENT_SHEET,
            R.string.tags_management_title to TAGS_MANAGEMENT_SHEET,
            R.string.rules_title to RULES_MANAGEMENT_SHEET,
        ),
        listOf(
            R.string.screenshot_import_title to SCREENSHOT_IMPORT_SHEET,
            R.string.statement_import_title to STATEMENT_IMPORT_SHEET,
        ),
    )
    for (group in groups) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth()) {
                for ((label, destination) in group) {
                    ButtonRow(text = stringResource(label), onClick = { app.openSheet(PathState(destination)) })
                }
            }
        }
    }
}
