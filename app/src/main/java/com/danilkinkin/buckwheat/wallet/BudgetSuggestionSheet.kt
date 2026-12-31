package com.danilkinkin.buckwheat.wallet

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.ui.PrimaryAction
import com.danilkinkin.buckwheat.ui.motionDuration
import com.danilkinkin.buckwheat.ui.featureCardColors
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.util.countDays
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.toDate
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

const val BUDGET_SUGGESTION_SHEET = "budgetSuggestion"
const val BUDGET_SUGGESTION_MODE = "mode"
const val BUDGET_SUGGESTION_MODE_SUGGESTED = "suggested"
const val BUDGET_SUGGESTION_MODE_PREVIOUS = "previous"

private const val CURRENT_BUDGET_KEY = -1
private const val DEFAULT_MODE = BUDGET_SUGGESTION_MODE_SUGGESTED

@Composable
internal fun BudgetSuggestionSheet(
    model: SpendsViewModel,
    mode: String,
    onBack: () -> Unit,
    onApply: (Map<String, Any?>) -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        BudgetSuggestionContent(model, mode, onBack, onApply)
    }
}

@Composable
private fun BudgetSuggestionContent(
    model: SpendsViewModel,
    mode: String,
    onBack: () -> Unit,
    onApply: (Map<String, Any?>) -> Unit,
) {
    val pastMode = mode == BUDGET_SUGGESTION_MODE_PREVIOUS
    val context = LocalContext.current
    val currency by model.currency.collectAsStateWithLifecycle()
    val budget by model.budget.collectAsStateWithLifecycle()
    val spentThisPeriod by model.spent.collectAsStateWithLifecycle()
    val startPeriodDate by model.startPeriodDate.collectAsStateWithLifecycle()
    val finishPeriodDate by model.finishPeriodDate.collectAsStateWithLifecycle()
    val archived by model.archivedTransactions.collectAsStateWithLifecycle()
    val periods by model.budgetPeriods.collectAsStateWithLifecycle()
    val currentSpends by model.spends.collectAsStateWithLifecycle(initialValue = emptyList())

    var lookbackName by rememberSaveable { mutableStateOf(BudgetLookback.THREE.name) }
    val lookback = remember(lookbackName) {
        runCatching { BudgetLookback.valueOf(lookbackName) }.getOrDefault(BudgetLookback.THREE)
    }
    val history = remember(currentSpends, archived, periods) {
        buildBudgetHistory(currentSpends, archived, periods, LocalDate.now())
    }
    val suggestion = remember(history, lookback) { history.suggestionFor(lookback) }
    val previousPeriods = remember(history, lookback) { history.previousFor(lookback, LocalDate.now()) }

    val currentSaved = budget.takeIf { it > BigDecimal.ZERO }
    val finishDate = finishPeriodDate
    val currentLength = if (finishDate != null) {
        countDays(finishDate, startPeriodDate)
    } else {
        null
    }
    var selectedKey by rememberSaveable { mutableIntStateOf(CURRENT_BUDGET_KEY) }
    val resolvedKey = when {
        selectedKey == CURRENT_BUDGET_KEY && currentSaved != null -> CURRENT_BUDGET_KEY
        selectedKey != CURRENT_BUDGET_KEY && previousPeriods.any { it.id == selectedKey } -> selectedKey
        currentSaved != null -> CURRENT_BUDGET_KEY
        previousPeriods.isNotEmpty() -> previousPeriods.first().id
        else -> CURRENT_BUDGET_KEY
    }
    val selectedPeriod = previousPeriods.firstOrNull { it.id == resolvedKey }
    val selectedAmount = if (resolvedKey == CURRENT_BUDGET_KEY) currentSaved else selectedPeriod?.budget

    fun money(value: BigDecimal) = numberFormat(context, value, currency, exact = true)

    val applyEnabled = if (pastMode) selectedAmount != null else suggestion != null
    val applyBudget: Map<String, Any?>? = if (pastMode) {
        when {
            resolvedKey == CURRENT_BUDGET_KEY && currentSaved != null -> buildMap {
                put("budget", currentSaved)
                currentLength?.takeIf { it > 0 }?.let { put("days", it) }
            }
            selectedPeriod != null -> mapOf("budget" to selectedPeriod.budget, "days" to selectedPeriod.days)
            else -> null
        }
    } else {
        suggestion?.let { mapOf("budget" to it.suggested) }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(
                top = LocalBottomSheetScrollState.current.topPadding,
                bottom = LocalWindowInsets.current.calculateBottomPadding(),
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.bill_close))
            }
            Surface(
                modifier = Modifier.size(36.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(
                            if (pastMode) R.drawable.ic_autorenew else R.drawable.ic_equalizer
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(
                    if (pastMode) R.string.budget_previous_title else R.string.budget_suggestion_title
                ),
                style = MaterialTheme.typography.titleLarge,
            )
        }

        LookbackSelector(selected = lookback, onSelect = { lookbackName = it.name })

        if (pastMode) {
            PreviousHero(
                amount = selectedAmount,
                current = resolvedKey == CURRENT_BUDGET_KEY,
                range = when {
                    resolvedKey == CURRENT_BUDGET_KEY -> currentDateRange(startPeriodDate.toLocalDate(), finishPeriodDate?.toLocalDate())
                    selectedPeriod != null -> dateRangeLabel(selectedPeriod.start, selectedPeriod.finish)
                    else -> null
                },
                days = if (resolvedKey == CURRENT_BUDGET_KEY) currentLength else selectedPeriod?.days,
                spent = if (resolvedKey == CURRENT_BUDGET_KEY) spentThisPeriod else selectedPeriod?.spent,
                money = ::money,
            )

            if (previousPeriods.isEmpty() && currentSaved == null) {
                EmptyHistoryState(
                    iconRes = R.drawable.ic_calendar,
                    text = stringResource(R.string.budget_previous_empty),
                )
            } else {
                val options = buildList {
                    if (currentSaved != null) {
                        add(
                            PreviousOption(
                                key = CURRENT_BUDGET_KEY,
                                iconRes = R.drawable.ic_balance_wallet,
                                title = stringResource(R.string.budget_current_saved),
                                subtitle = currentDateRange(
                                    startPeriodDate.toLocalDate(),
                                    finishPeriodDate?.toLocalDate(),
                                ).orEmpty(),
                                amount = money(currentSaved),
                                spentText = money(spentThisPeriod),
                                spent = spentThisPeriod,
                                budget = currentSaved,
                            )
                        )
                    }
                    previousPeriods.forEach { period ->
                        add(
                            PreviousOption(
                                key = period.id,
                                iconRes = R.drawable.ic_calendar,
                                title = dateRangeLabel(period.start, period.finish),
                                subtitle = pluralStringResource(
                                    R.plurals.days_count,
                                    period.days,
                                    period.days.toString(),
                                ),
                                amount = money(period.budget),
                                spentText = money(period.spent),
                                spent = period.spent,
                                budget = period.budget,
                            )
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.chunked(2).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { option ->
                                PreviousOptionCard(
                                    modifier = Modifier.weight(1f),
                                    selected = resolvedKey == option.key,
                                    onClick = { selectedKey = option.key },
                                    iconRes = option.iconRes,
                                    title = option.title,
                                    subtitle = option.subtitle,
                                    amount = option.amount,
                                    spentText = option.spentText,
                                    spent = option.spent,
                                    budget = option.budget,
                                )
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            if (suggestion == null) {
                EmptyHistoryState(
                    iconRes = R.drawable.ic_equalizer,
                    text = stringResource(R.string.budget_suggestion_empty),
                )
            } else {
                SuggestionHero(suggestion = suggestion, money = ::money)
                MonthlyChartCard(months = suggestion.months)
                Text(
                    text = stringResource(R.string.budget_suggestion_history),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestion.months.asReversed().chunked(2).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { month ->
                                MonthHistoryCard(
                                    month = month,
                                    money = ::money,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        PrimaryAction(
            onClick = { applyBudget?.let(onApply) },
            modifier = Modifier.fillMaxWidth(),
            enabled = applyEnabled && applyBudget != null,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_apply),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.apply))
        }
    }
}

@Composable
private fun LookbackSelector(
    selected: BudgetLookback,
    onSelect: (BudgetLookback) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BudgetLookback.entries.forEach { option ->
            FilterChip(
                modifier = Modifier.weight(1f),
                selected = selected == option,
                onClick = { onSelect(option) },
                shape = CircleShape,
                label = {
                    Text(
                        text = stringResource(lookbackLabelRes(option)),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                },
            )
        }
    }
}

private fun lookbackLabelRes(lookback: BudgetLookback): Int = when (lookback) {
    BudgetLookback.ONE -> R.string.budget_lookback_1m
    BudgetLookback.THREE -> R.string.budget_lookback_3m
    BudgetLookback.SIX -> R.string.budget_lookback_6m
    BudgetLookback.TWELVE -> R.string.budget_lookback_12m
    BudgetLookback.ALL -> R.string.budget_lookback_all
}

@Composable
private fun SuggestionHero(
    suggestion: BudgetSuggestion,
    money: (BigDecimal) -> String,
) {
    val colors = MaterialTheme.colorScheme
    val heroDuration = motionDuration(220)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.primaryContainer,
    ) {
        Column(
            Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_equalizer),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onPrimaryContainer,
                )
                Text(
                    text = stringResource(R.string.budget_suggestion_value),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onPrimaryContainer,
                )
            }
            AnimatedContent(
                targetState = suggestion.suggested,
                transitionSpec = {
                    fadeIn(tween(heroDuration)) togetherWith fadeOut(tween(heroDuration))
                },
                label = "budget_suggestion_value",
            ) { amount ->
                Text(
                    text = money(amount),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onPrimaryContainer,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_calendar),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = colors.onPrimaryContainer,
                )
                Text(
                    text = monthRangeLabel(suggestion.from, suggestion.to),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onPrimaryContainer,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HeroMetric(
                    modifier = Modifier.weight(1f),
                    iconRes = R.drawable.ic_analytics,
                    label = stringResource(R.string.patterns_avg_month),
                    value = money(suggestion.average),
                )
                HeroMetric(
                    modifier = Modifier.weight(1f),
                    iconRes = R.drawable.ic_calendar,
                    label = stringResource(R.string.budget_suggestion_window),
                    value = pluralStringResource(
                        R.plurals.budget_suggestion_months_used,
                        suggestion.monthCount,
                        suggestion.monthCount,
                    ),
                )
            }
        }
    }
}

@Composable
private fun HeroMetric(
    modifier: Modifier,
    iconRes: Int,
    label: String,
    value: String,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = colors.onPrimaryContainer.copy(alpha = 0.08f),
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = colors.onPrimaryContainer,
            )
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onPrimaryContainer.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MonthlyChartCard(months: List<BudgetHistoryMonth>) {
    val colors = MaterialTheme.colorScheme
    val maxSpent = months.maxOfOrNull { it.spent } ?: BigDecimal.ZERO
    val maxBudget = months.mapNotNull { it.budget }.maxOrNull() ?: BigDecimal.ZERO
    val scale = listOf(maxSpent, maxBudget, BigDecimal.ONE).maxOrNull() ?: BigDecimal.ONE

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = featureCardShape,
        colors = featureCardColors(),
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_analytics),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = colors.primary,
                    )
                    Text(
                        text = stringResource(R.string.patterns_tag_monthly_spend),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LegendDot(colors.primary, stringResource(R.string.spent_budget))
                    LegendDot(colors.secondary, stringResource(R.string.period_budget_label))
                }
            }
            if (months.size == 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    MonthBar(
                        month = months.single(),
                        scale = scale,
                        modifier = Modifier.width(48.dp),
                    )
                }
            } else if (months.size <= 6) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    months.forEach { month ->
                        MonthBar(
                            month = month,
                            scale = scale,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    months.forEach { month ->
                        MonthBar(
                            month = month,
                            scale = scale,
                            modifier = Modifier.width(30.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MonthBar(
    month: BudgetHistoryMonth,
    scale: BigDecimal,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val spentTarget = if (scale > BigDecimal.ZERO) {
        month.spent.divide(scale, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val budgetTarget = month.budget?.let { budget ->
        if (scale > BigDecimal.ZERO) {
            budget.divide(scale, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
    } ?: 0f
    val barDuration = motionDuration(450)
    val spentFraction by animateFloatAsState(
        targetValue = if (month.spent > BigDecimal.ZERO) spentTarget.coerceAtLeast(0.05f) else 0f,
        animationSpec = tween(barDuration),
        label = "budget_spent_bar",
    )
    val budgetFraction by animateFloatAsState(
        targetValue = budgetTarget,
        animationSpec = tween(barDuration),
        label = "budget_limit_bar",
    )
    val overBudget = month.budget != null && month.spent > month.budget
    val barColor = if (overBudget) colors.error else colors.primary
    val locale = LocalConfiguration.current.locales[0]
    val label = remember(month.month, locale) {
        DateTimeFormatter.ofPattern("MMM", locale).format(month.month.atDay(1))
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surfaceVariant.copy(alpha = 0.45f)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            if (month.budget != null && budgetFraction > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(budgetFraction)
                        .background(colors.secondary.copy(alpha = 0.28f)),
                )
            }
            if (month.spent > BigDecimal.ZERO && spentFraction > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(spentFraction)
                        .clip(RoundedCornerShape(6.dp))
                        .background(barColor),
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun MonthHistoryCard(
    month: BudgetHistoryMonth,
    money: (BigDecimal) -> String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val monthLabel = remember(month.month, locale) {
        DateTimeFormatter.ofPattern("MMM yyyy", locale).format(month.month.atDay(1))
    }
    val dateRange = remember(month.month, locale) {
        val formatter = DateTimeFormatter.ofPattern("d MMM", locale)
        val from = month.month.atDay(1)
        val to = month.month.atEndOfMonth()
        "${from.dayOfMonth}–${formatter.format(to)}"
    }
    val overBudget = month.budget != null && month.spent > month.budget
    val usage = month.budget?.takeIf { it > BigDecimal.ZERO }?.let { budget ->
        month.spent.divide(budget, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
    } ?: 0f
    val iconContainer = if (overBudget) colors.errorContainer else colors.primaryContainer
    val iconTint = if (overBudget) colors.onErrorContainer else colors.onPrimaryContainer

    Surface(
        modifier = modifier,
        shape = featureCardShape,
        color = colors.surfaceContainer,
    ) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                modifier = Modifier.size(32.dp),
                shape = CircleShape,
                color = iconContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_calendar),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = iconTint,
                    )
                }
            }
            Text(
                text = monthLabel,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = dateRange,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = money(month.spent),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LinearProgressIndicator(
                progress = { usage },
                color = if (overBudget) colors.error else colors.primary,
                trackColor = colors.surfaceVariant,
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
            )
            Text(
                text = month.budget?.let {
                    stringResource(R.string.period_summary_budget, money(it))
                } ?: stringResource(R.string.budget_suggestion_no_limit),
                style = MaterialTheme.typography.labelSmall,
                color = if (overBudget) colors.error else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private data class PreviousOption(
    val key: Int,
    val iconRes: Int,
    val title: String,
    val subtitle: String,
    val amount: String,
    val spentText: String,
    val spent: BigDecimal,
    val budget: BigDecimal,
)

@Composable
private fun PreviousHero(
    amount: BigDecimal?,
    current: Boolean,
    range: String?,
    days: Int?,
    spent: BigDecimal?,
    money: (BigDecimal) -> String,
) {
    val colors = MaterialTheme.colorScheme
    val heroDuration = motionDuration(220)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.secondaryContainer,
    ) {
        Column(
            Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = painterResource(if (current) R.drawable.ic_balance_wallet else R.drawable.ic_calendar),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSecondaryContainer,
                )
                Text(
                    text = stringResource(
                        if (current) R.string.budget_current_saved else R.string.budget_previous_period
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSecondaryContainer,
                )
            }
            AnimatedContent(
                targetState = amount,
                transitionSpec = {
                    fadeIn(tween(heroDuration)) togetherWith fadeOut(tween(heroDuration))
                },
                label = "previous_budget_value",
            ) { value ->
                Text(
                    text = value?.let(money) ?: "—",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSecondaryContainer,
                )
            }
            if (range != null || days != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_calendar),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = colors.onSecondaryContainer,
                    )
                    val rangeText = listOfNotNull(
                        range,
                        days?.let { pluralStringResource(R.plurals.days_count, it, it.toString()) },
                    ).joinToString(" · ")
                    Text(
                        text = rangeText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSecondaryContainer,
                    )
                }
            }
            if (amount != null && spent != null && amount > BigDecimal.ZERO) {
                val usage = spent.divide(amount, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
                val percent = (usage * 100).toInt()
                val barColor = when {
                    usage >= 1f -> colors.error
                    usage >= 0.8f -> colors.tertiary
                    else -> colors.primary
                }
                LinearProgressIndicator(
                    progress = { usage },
                    color = barColor,
                    trackColor = colors.onSecondaryContainer.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                )
                Text(
                    text = stringResource(R.string.monthly_report_used, percent),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun PreviousOptionCard(
    modifier: Modifier = Modifier,
    selected: Boolean,
    onClick: () -> Unit,
    iconRes: Int,
    title: String,
    subtitle: String,
    amount: String,
    spentText: String,
    spent: BigDecimal,
    budget: BigDecimal,
) {
    val colors = MaterialTheme.colorScheme
    val shape = featureCardShape
    val usage = if (budget > BigDecimal.ZERO) {
        spent.divide(budget, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val progressColor = when {
        usage >= 1f -> colors.error
        usage >= 0.8f -> colors.tertiary
        else -> colors.primary
    }

    Surface(
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = if (selected) colors.primaryContainer.copy(alpha = 0.55f) else colors.surfaceContainer,
        border = if (selected) BorderStroke(1.5.dp, colors.primary) else null,
    ) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.size(34.dp),
                    shape = CircleShape,
                    color = if (selected) colors.primary else colors.secondaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                            tint = if (selected) colors.onPrimary else colors.onSecondaryContainer,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                SelectionDot(selected)
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = amount,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LinearProgressIndicator(
                progress = { usage },
                color = progressColor,
                trackColor = colors.surfaceVariant,
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_money),
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = colors.onSurfaceVariant,
                )
                Text(
                    text = spentText,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SelectionDot(selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.5f)),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(colors.onPrimary),
            )
        }
    }
}

@Composable
private fun EmptyHistoryState(iconRes: Int, text: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = featureCardShape,
        colors = featureCardColors(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun monthRangeLabel(from: LocalDate, to: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("MMM yyyy", locale) }
    val first = formatter.format(from)
    val last = formatter.format(to)
    return if (YearMonth.from(from) == YearMonth.from(to)) first else "$first – $last"
}

@Composable
private fun dateRangeLabel(start: LocalDate, finish: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("dd MMM yy", locale) }
    return "${formatter.format(start)} – ${formatter.format(finish)}"
}

@Composable
private fun currentDateRange(start: LocalDate, finish: LocalDate?): String? {
    if (finish == null) return null
    return dateRangeLabel(start, finish)
}
