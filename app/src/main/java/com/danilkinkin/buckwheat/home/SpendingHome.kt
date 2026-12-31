package com.danilkinkin.buckwheat.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.analytics.ANALYTICS_SHEET
import com.danilkinkin.buckwheat.tools.ToolsScreen
import com.danilkinkin.buckwheat.tools.DashboardConfig
import com.danilkinkin.buckwheat.tools.PeriodCycleConfig
import com.danilkinkin.buckwheat.tools.LoanPolarity
import com.danilkinkin.buckwheat.tools.goalProgress
import com.danilkinkin.buckwheat.tools.rememberDashboardConfig
import com.danilkinkin.buckwheat.settings.GOALS_SHEET
import com.danilkinkin.buckwheat.settings.GoalsViewModel
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.budget.isBudgetPaused
import com.danilkinkin.buckwheat.history.History
import com.danilkinkin.buckwheat.settings.SETTINGS_SECTION_SHEET
import com.danilkinkin.buckwheat.settings.SETTINGS_SHEET
import com.danilkinkin.buckwheat.settings.SettingsSection
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.toLocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun SpendingHome(spends: SpendsViewModel, app: AppViewModel, onAdd: () -> Unit) {
    var history by rememberSaveable { mutableStateOf(false) }
    var form by rememberSaveable { mutableStateOf(false) }
    var toolsOpen by rememberSaveable { mutableStateOf(false) }
    var fullScreenCard by rememberSaveable { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    if (form) {
        SpendForm(spends, onClose = { form = false })
        return
    }
    if (toolsOpen) {
        ToolsScreen(spends, app, onClose = { toolsOpen = false })
        return
    }
    BackHandler(toolsOpen || history) {
        if (fullScreenCard != null) fullScreenCard = null else history = false
    }
    BackHandler(fullScreenCard != null) { fullScreenCard = null }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (history) {
                History(Modifier.weight(1f).fillMaxWidth(), onClose = { history = false })
            } else {
                Column(
                    Modifier.weight(1f).widthIn(max = 680.dp).fillMaxWidth()
                        .verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.dashboard_title), Modifier.weight(1f),
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                        )
                        TextButton(onClick = {
                            app.openSheet(PathState(SETTINGS_SECTION_SHEET,
                                mapOf("section" to SettingsSection.EXPERIMENTS.key)))
                        }) { Text(stringResource(R.string.dashboard_action)) }
                    }
                    SpendingOverview(
                        spends, app,
                        onHistory = { history = true },
                        onOpenTools = { toolsOpen = true },
                        onlyCard = fullScreenCard,
                        onOpenFullScreen = { fullScreenCard = it },
                        onCloseFullScreen = { fullScreenCard = null },
                    )
                }
            }
            HorizontalDivider()
            Row(
                Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Destination(R.drawable.ic_home, R.string.dashboard_home, !history) {
                    history = false
                    scope.launch { scroll.scrollTo(0) }
                }
                Destination(R.drawable.ic_analytics, R.string.analytics_title) {
                    app.openSheet(PathState(ANALYTICS_SHEET))
                }
                Surface(
                    onClick = { form = true }, modifier = Modifier.width(88.dp).heightIn(min = 64.dp),
                    color = MaterialTheme.colorScheme.primary,
                    shape = MaterialTheme.shapes.extraLarge,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        Icon(painterResource(R.drawable.ic_add), null, Modifier.size(28.dp))
                        Text(stringResource(R.string.dashboard_add), style = MaterialTheme.typography.labelMedium)
                    }
                }
                Destination(R.drawable.ic_search, R.string.dashboard_history, history) { history = true }
                Destination(R.drawable.ic_settings, R.string.settings_title) {
                    app.openSheet(PathState(SETTINGS_SHEET))
                }
            }
        }
    }
}

@Composable
private fun RowScope.Destination(icon: Int, title: Int, active: Boolean = false, action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.weight(1f).selectable(active, role = Role.Tab, onClick = action).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), null, Modifier.size(24.dp),
            tint = if (active) colors.primary else colors.onSurfaceVariant)
        Text(stringResource(title), style = MaterialTheme.typography.labelMedium,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun SpendingOverview(
    spends: SpendsViewModel,
    app: AppViewModel,
    onHistory: () -> Unit,
    onOpenTools: () -> Unit = {},
    onlyCard: String? = null,
    onOpenFullScreen: (String) -> Unit = {},
    onCloseFullScreen: () -> Unit = {},
) {
    val context = LocalContext.current
    val currency by spends.currency.collectAsStateWithLifecycle()
    val rows by spends.periodBudgetSpends.collectAsStateWithLifecycle()
    val budget by spends.budget.collectAsStateWithLifecycle()
    val budgetCurrency by spends.budgetCurrency.collectAsStateWithLifecycle()
    val scope by spends.budgetScope.collectAsStateWithLifecycle()
    val start by spends.startPeriodDate.collectAsStateWithLifecycle()
    val (config, _) = rememberDashboardConfig()
    val goalsViewModel = hiltViewModel<GoalsViewModel>()
    val goals by goalsViewModel.goals.collectAsStateWithLifecycle()
    val goalLoanStats by goalsViewModel.loanStatsByGoal.collectAsStateWithLifecycle()
    val goalLoanPolarities by goalsViewModel.loanPolarities.collectAsStateWithLifecycle()
    val today by produceState(LocalDate.now()) {
        while (true) {
            value = LocalDate.now()
            delay(60_000)
        }
    }
    val summary = remember(rows, today) { spendingSummary(rows, today) }
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    fun money(value: BigDecimal) = numberFormat(context, value, currency)
    fun visible(key: String) = (onlyCard == null || onlyCard == key) && config.isVisible(key)
    fun cardSummary(key: String): SpendingSummary {
        val cycle = config.cycles[key] ?: return summary
        val (from, to) = cycle.resolve(today)
        val filtered = rows.filter { tx ->
            val d = tx.date.toLocalDate()
            (from == null || d >= from) && (to == null || d <= to)
        }
        return spendingSummary(filtered, today)
    }
    @Composable
    fun Heading(key: String, label: Int) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(label), Modifier.weight(1f), style = type.titleLarge)
            if (config.cycles.containsKey(key)) {
                val c = config.cycleFor(key)
                val (f, t) = c.resolve(today)
                Text("$f–$t", style = type.labelSmall, color = colors.onSurfaceVariant)
            }
            if (onlyCard == null && key in config.fullScreen) {
                TextButton(onClick = { onOpenFullScreen(key) }) {
                    Text(stringResource(R.string.tools_full_screen))
                }
            }
        }
    }

    if (onlyCard != null) {
        TextButton(onClick = onCloseFullScreen) {
            Text(stringResource(R.string.tools_exit_full_screen))
        }
    }

    val ordered = config.orderedKeys().filter { it != "enabled" && visible(it) }
    for (key in ordered) {
        when (key) {
            "budget" -> {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.primaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.dashboard_spent), style = type.titleMedium)
                        if (scope.accountIds.isNotBlank()) {
                            Text(stringResource(R.string.budget_scope_accounts_title), style = type.labelMedium)
                        }
                        Text(money(summary.total), style = type.displaySmall, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.dashboard_day, stringResource(R.string.dashboard_today),
                            money(summary.days.last())), style = type.titleMedium)
                        if (isBudgetPaused(budgetCurrency, currency.value)) {
                            Text(stringResource(R.string.budget_paused_description, budgetCurrency, currency.value.orEmpty()))
                        } else if (budget.signum() > 0 && !NumberDisplayConfig.maskAmounts) {
                            val left = budget - summary.total
                            val used = summary.total.divide(budget, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
                            LinearProgressIndicator(progress = { used }, modifier = Modifier.fillMaxWidth(),
                                color = if (left.signum() < 0) colors.error else colors.primary,
                                trackColor = colors.onPrimaryContainer.copy(alpha = 0.14f))
                            Text(stringResource(if (left.signum() < 0) R.string.dashboard_over
                                else R.string.dashboard_left, money(left.abs())), style = type.bodyMedium)
                        }
                    }
                }
            }
            "highlights" -> {
                Heading("highlights", R.string.dashboard_stats)
                val s = cardSummary("highlights")
                if (s.recent.isEmpty() && onlyCard != null) {
                    Text(stringResource(R.string.no_spends), style = type.titleMedium)
                    Text(stringResource(R.string.dashboard_empty))
                }
                PeriodHighlights(s, ::money)
            }
            "week" -> if (!NumberDisplayConfig.maskAmounts) {
                Heading("week", R.string.dashboard_week)
                WeekChart(summary.days, today, start.toLocalDate(), ::money)
            }
            "categories" -> if (summary.expenses.isNotEmpty() && !NumberDisplayConfig.maskAmounts) {
                Heading("categories", R.string.dashboard_categories)
                DashboardCharts(spends, app, cardSummary("categories").expenses,
                    categoriesEnabled = true, trendsEnabled = false)
            }
            "trends" -> if (summary.expenses.isNotEmpty() && !NumberDisplayConfig.maskAmounts) {
                Heading("trends", R.string.dashboard_trends)
                DashboardCharts(spends, app, cardSummary("trends").expenses,
                    categoriesEnabled = false, trendsEnabled = true)
            }
            "recent" -> {
                Heading("recent", R.string.dashboard_recent)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onHistory) { Text(stringResource(R.string.dashboard_history)) }
                }
                val recent = cardSummary("recent").recent
                if (recent.isEmpty()) {
                    Text(stringResource(R.string.no_spends), style = type.titleMedium)
                }
                recent.forEach { row ->
                    Row(Modifier.fillMaxWidth().clickable(onClick = onHistory).heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(row.comment.ifBlank { stringResource(R.string.dashboard_expense) },
                                maxLines = 1, overflow = TextOverflow.Ellipsis, style = type.titleMedium)
                            Text(date.format(row.date.toLocalDate()), style = type.bodySmall, color = colors.onSurfaceVariant)
                        }
                        Text(money(row.value), style = type.titleMedium)
                    }
                }
            }
            "goals" -> {
                Heading("goals", R.string.goals_title)
                val pinned = if (config.pinnedGoalIds.isEmpty()) goals else goals.filter { it.id in config.pinnedGoalIds }
                val shown = if (pinned.isEmpty()) goals else pinned
                if (shown.isEmpty()) {
                    Text(stringResource(R.string.goals_empty), style = type.bodyMedium,
                        color = colors.onSurfaceVariant)
                }
                shown.forEach { goal ->
                    val loanPolarity = goalLoanPolarities[goal.id] ?: LoanPolarity.NONE
                    val isLoan = loanPolarity != LoanPolarity.NONE
                    val loanStats = goalLoanStats[goal.id]
                    val savedAmount = if (isLoan) {
                        loanStats?.paidBack ?: goal.currentAmount
                    } else {
                        goal.currentAmount
                    }
                    val progress = goalProgress(goal.targetAmount, savedAmount, BigDecimal.ZERO)
                    val outstanding = loanStats?.outstanding
                        ?: goal.targetAmount.subtract(savedAmount).max(BigDecimal.ZERO)
                    val loanTypeLabel = when (loanPolarity) {
                        LoanPolarity.LENT -> R.string.tools_goal_loan_lent
                        LoanPolarity.BORROWED -> R.string.tools_goal_loan_borrowed
                        LoanPolarity.NONE -> null
                    }
                    Surface(
                        onClick = { app.openSheet(PathState(GOALS_SHEET)) },
                        shape = MaterialTheme.shapes.large,
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(goal.name, Modifier.weight(1f), style = type.titleMedium,
                                    fontWeight = FontWeight.SemiBold)
                                Text("${money(progress.total)} / ${money(progress.target)}",
                                    style = type.labelLarge)
                            }
                            if (isLoan && loanTypeLabel != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        stringResource(loanTypeLabel),
                                        style = type.labelSmall,
                                        color = colors.secondary,
                                    )
                                    Text(
                                        stringResource(
                                            R.string.tools_goal_loan_outstanding,
                                            money(outstanding),
                                        ),
                                        style = type.labelSmall,
                                        color = if (outstanding.signum() > 0) {
                                            colors.error
                                        } else {
                                            colors.primary
                                        },
                                    )
                                }
                            }
                            LinearProgressIndicator(progress = { progress.fraction },
                                modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
            "tools" -> {
                if (onlyCard == null) FeatureDirectory(app, spends, onOpenTools)
            }
        }
    }
}

@Composable
private fun WeekChart(days: List<BigDecimal>, today: LocalDate, start: LocalDate, money: (BigDecimal) -> String) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val peak = days.maxOrNull() ?: BigDecimal.ZERO
    val short = DateTimeFormatter.ofPattern("EE")
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    var selected by remember(today, start) { mutableIntStateOf(days.lastIndex) }
    fun day(index: Int) = today.minusDays((days.lastIndex - index).toLong())
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.dashboard_week), Modifier.padding(horizontal = 16.dp), style = type.titleLarge)
            Text(stringResource(R.string.dashboard_day, date.format(day(selected)), money(days[selected])),
                Modifier.padding(horizontal = 16.dp), style = type.titleMedium)
            Row(Modifier.fillMaxWidth()) {
                days.forEachIndexed { index, value ->
                    val current = day(index)
                    if (current < start) {
                        Spacer(Modifier.weight(1f))
                        return@forEachIndexed
                    }
                    val label = stringResource(R.string.dashboard_day, date.format(current), money(value))
                    val ratio = if (peak.signum() <= 0) 0f else
                        value.divide(peak, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
                    Column(
                        Modifier.weight(1f).semantics { contentDescription = label }
                            .selectable(index == selected, role = Role.Button) { selected = index },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.height(100.dp), contentAlignment = Alignment.BottomCenter) {
                            Box(Modifier.width(22.dp).height((96 * ratio).dp.coerceAtLeast(2.dp))
                                .background(if (index == selected) colors.primary else colors.outline,
                                    MaterialTheme.shapes.small))
                        }
                        Text(short.format(current), style = type.labelMedium,
                            fontWeight = if (index == selected) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            if (peak.signum() > 0) {
                Text(stringResource(R.string.dashboard_peak, date.format(day(days.indexOf(peak))), money(peak)),
                    Modifier.padding(horizontal = 16.dp), style = type.bodyMedium)
            }
        }
    }
}
