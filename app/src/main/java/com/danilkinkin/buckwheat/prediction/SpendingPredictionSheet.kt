package com.danilkinkin.buckwheat.prediction

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.ui.featureCardColors
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.ui.motionDuration
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val SPENDING_PREDICTION_SHEET = "spendingPrediction"

private data class BacktestCacheKey(
    val today: LocalDate,
    val lookback: PredictionLookback,
    val spendsHash: Int,
    val archivedHash: Int,
    val transactionsHash: Int,
    val spendsCount: Int,
    val archivedCount: Int,
    val transactionsCount: Int,
)

private object BacktestCache {
    private var key: BacktestCacheKey? = null
    private var result: PredictionBacktestResult? = null

    fun get(key: BacktestCacheKey): PredictionBacktestResult? =
        if (key == this.key) result else null

    fun put(key: BacktestCacheKey, value: PredictionBacktestResult) {
        this.key = key
        result = value
    }
}

@Composable
internal fun SpendingPredictionSheet(
    model: SpendsViewModel,
    onBack: () -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        SpendingPredictionContent(model, onBack)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpendingPredictionContent(
    model: SpendsViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val currency by model.currency.collectAsStateWithLifecycle()
    val finishPeriodDate by model.finishPeriodDate.collectAsStateWithLifecycle()
    val restBudget by model.restBudget.collectAsStateWithLifecycle()
    val recurringTemplates by model.recurringTemplates.collectAsStateWithLifecycle()
    val pendingRecurring by model.pendingRecurringCharges.collectAsStateWithLifecycle()
    val budgetPeriods by model.budgetPeriods.collectAsStateWithLifecycle()
    val activeSpends by model.spends.collectAsStateWithLifecycle(initialValue = emptyList())
    val activeTransactions by model.transactions.collectAsStateWithLifecycle(initialValue = emptyList())
    val archived by model.archivedTransactions.collectAsStateWithLifecycle()
    val accuracyStore = remember(context) { PredictionAccuracyStore(context) }
    var lastAccuracy by remember { mutableStateOf<PredictionAccuracy?>(null) }
    var backtest by remember { mutableStateOf<PredictionBacktestResult?>(null) }

    val today = LocalDate.now()
    var periodName by rememberSaveable { mutableStateOf(PredictionPeriod.NEXT_30_DAYS.name) }
    val period = remember(periodName) {
        runCatching { PredictionPeriod.valueOf(periodName) }.getOrDefault(PredictionPeriod.NEXT_30_DAYS)
    }
    var lookbackName by rememberSaveable { mutableStateOf(PredictionLookback.TWELVE.name) }
    val lookback = remember(lookbackName) {
        runCatching { PredictionLookback.valueOf(lookbackName) }.getOrDefault(PredictionLookback.TWELVE)
    }
    var customStartDay by rememberSaveable { mutableLongStateOf(today.plusDays(1).toEpochDay()) }
    var customEndDay by rememberSaveable { mutableLongStateOf(today.plusDays(30).toEpochDay()) }
    val customStart = remember(customStartDay) { LocalDate.ofEpochDay(customStartDay) }
    val customEnd = remember(customEndDay) { LocalDate.ofEpochDay(customEndDay) }
    var picker by rememberSaveable { mutableStateOf<String?>(null) }

    val finishDate = finishPeriodDate?.toLocalDate()
    val prediction = remember(
        activeSpends,
        archived,
        activeTransactions,
        recurringTemplates,
        pendingRecurring,
        budgetPeriods,
        today,
        period,
        lookback,
        finishDate,
        customStart,
        customEnd,
    ) {
        predictSpending(
            activeSpends = activeSpends,
            archivedTransactions = archived,
            recurringTemplates = recurringTemplates,
            pendingRecurringCharges = pendingRecurring,
            today = today,
            period = period,
            lookback = lookback,
            finishDate = finishDate,
            customStart = customStart,
            customEnd = customEnd,
            activeTransactions = activeTransactions,
            budgetPeriods = budgetPeriods,
        )
    }

    LaunchedEffect(prediction, activeSpends, archived, today) {
        lastAccuracy = withContext(Dispatchers.IO) {
            prediction?.let { current ->
                accuracyStore.recordAndEvaluate(current, activeSpends, archived, today)
            } ?: accuracyStore.latestAccuracy()
        }
    }

    LaunchedEffect(prediction != null, activeSpends, archived, activeTransactions, today, lookback) {
        if (prediction == null) {
            backtest = null
            return@LaunchedEffect
        }
        val cacheKey = BacktestCacheKey(
            today = today,
            lookback = lookback,
            spendsHash = activeSpends.hashCode(),
            archivedHash = archived.hashCode(),
            transactionsHash = activeTransactions.hashCode(),
            spendsCount = activeSpends.size,
            archivedCount = archived.size,
            transactionsCount = activeTransactions.size,
        )
        val cached = BacktestCache.get(cacheKey)
        if (cached != null) {
            backtest = cached
            return@LaunchedEffect
        }
        backtest = null
        val computed = withContext(Dispatchers.Default) {
            runPredictionBacktest(
                activeSpends = activeSpends,
                archivedTransactions = archived,
                today = today,
                lookback = lookback,
                horizonDays = 30,
                origins = 4,
                stepDays = 7,
                activeTransactions = activeTransactions,
            )
        }
        BacktestCache.put(cacheKey, computed)
        backtest = computed
    }

    fun money(value: BigDecimal) = numberFormat(context, value, currency, exact = true)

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
                        painter = painterResource(R.drawable.ic_bill_analytics),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.prediction_heading),
                style = MaterialTheme.typography.titleLarge,
            )
        }

        PredictionPeriodSelector(
            selected = period,
            onSelect = { periodName = it.name },
            restEnabled = finishDate != null && finishDate > today,
        )
        if (period == PredictionPeriod.CUSTOM) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PredictionDateField(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.prediction_custom_start),
                    date = customStart,
                    onClick = { picker = "start" },
                )
                PredictionDateField(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.prediction_custom_end),
                    date = customEnd,
                    onClick = { picker = "end" },
                )
            }
        }
        PredictionLookbackSelector(selected = lookback, onSelect = { lookbackName = it.name })

        val customRangeInvalid = period == PredictionPeriod.CUSTOM && customEnd < customStart
        if (customRangeInvalid) {
            PredictionEmptyState(R.string.prediction_invalid_range)
        } else if (prediction == null) {
            PredictionEmptyState()
        } else {
            PredictionHero(prediction = prediction, money = ::money)
            PredictionExplanationCard(prediction = prediction, money = ::money)
            val matchesRemainingPeriod = finishDate != null &&
                prediction.range.from == today.plusDays(1) &&
                prediction.range.to == finishDate
            if (matchesRemainingPeriod) {
                PredictionBudgetComparison(
                    prediction = prediction,
                    remainingBudget = restBudget,
                    money = ::money,
                )
            }
            lastAccuracy?.let { accuracy ->
                PredictionAccuracyCard(accuracy = accuracy, money = ::money)
            }
            backtest?.takeIf { it.samples.isNotEmpty() }?.let { result ->
                PredictionBacktestCard(result = result, money = ::money)
            }
            if (prediction.detectedRecurring.isNotEmpty()) {
                PredictionDetectedRecurringCard(prediction = prediction, money = ::money)
            }
            PredictionCategoryCard(prediction = prediction, money = ::money)
            PredictionDayCard(prediction = prediction, money = ::money)
            Text(
                text = stringResource(R.string.prediction_model_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (picker != null) {
        val initialDate = if (picker == "start") customStart else customEnd
        key(picker) {
            val state = rememberDatePickerState(
                initialSelectedDateMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            )
            DatePickerDialog(
                onDismissRequest = { picker = null },
                confirmButton = {
                    TextButton(onClick = {
                        state.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            if (picker == "start") customStartDay = picked.toEpochDay()
                            else customEndDay = picked.toEpochDay()
                        }
                        picker = null
                    }) {
                        Text(stringResource(R.string.accept))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { picker = null }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            ) {
                DatePicker(state = state)
            }
        }
    }
}

@Composable
private fun PredictionPeriodSelector(
    selected: PredictionPeriod,
    onSelect: (PredictionPeriod) -> Unit,
    restEnabled: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PredictionPeriod.entries.forEach { option ->
            FilterChip(
                selected = selected == option,
                enabled = option != PredictionPeriod.REST_OF_PERIOD || restEnabled,
                onClick = { onSelect(option) },
                shape = CircleShape,
                label = {
                    Text(
                        text = stringResource(periodLabelRes(option)),
                        maxLines = 1,
                    )
                },
            )
        }
    }
}

private fun periodLabelRes(period: PredictionPeriod): Int = when (period) {
    PredictionPeriod.NEXT_30_DAYS -> R.string.prediction_period_30
    PredictionPeriod.REST_OF_PERIOD -> R.string.prediction_period_rest
    PredictionPeriod.NEXT_MONTH -> R.string.prediction_period_month
    PredictionPeriod.CUSTOM -> R.string.prediction_period_custom
}

private fun confidenceLabelRes(confidence: PredictionConfidence): Int = when (confidence) {
    PredictionConfidence.LOW -> R.string.prediction_confidence_low
    PredictionConfidence.MEDIUM -> R.string.prediction_confidence_medium
    PredictionConfidence.HIGH -> R.string.prediction_confidence_high
}

@Composable
private fun PredictionLookbackSelector(
    selected: PredictionLookback,
    onSelect: (PredictionLookback) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PredictionLookback.entries.forEach { option ->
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

private fun lookbackLabelRes(lookback: PredictionLookback): Int = when (lookback) {
    PredictionLookback.SIX -> R.string.prediction_lookback_6m
    PredictionLookback.TWELVE -> R.string.prediction_lookback_12m
    PredictionLookback.SIXTEEN -> R.string.prediction_lookback_16m
    PredictionLookback.TWENTY_FOUR -> R.string.prediction_lookback_24m
    PredictionLookback.ALL -> R.string.prediction_lookback_all
}

@Composable
private fun PredictionDateField(
    modifier: Modifier,
    label: String,
    date: LocalDate,
    onClick: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("dd MMM yyyy", locale) }
    Surface(
        modifier = modifier.clip(featureCardShape).clickable(onClick = onClick),
        shape = featureCardShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_calendar),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = formatter.format(date),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun PredictionHero(
    prediction: SpendingPrediction,
    money: (BigDecimal) -> String,
) {
    val colors = MaterialTheme.colorScheme
    val motion = motionDuration(220)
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
                    painter = painterResource(R.drawable.ic_analytics),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onPrimaryContainer,
                )
                Text(
                    text = stringResource(R.string.prediction_total),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onPrimaryContainer,
                )
            }
            AnimatedContent(
                targetState = prediction.total,
                transitionSpec = { fadeIn(tween(motion)) togetherWith fadeOut(tween(motion)) },
                label = "prediction_total",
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
                    text = predictionRangeLabel(prediction.range),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onPrimaryContainer,
                )
            }
            Text(
                text = stringResource(
                    R.string.prediction_likely_range,
                    money(prediction.lowTotal),
                    money(prediction.highTotal),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onPrimaryContainer.copy(alpha = 0.88f),
            )
            Text(
                text = stringResource(confidenceLabelRes(prediction.confidence)),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onPrimaryContainer.copy(alpha = 0.78f),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PredictionMetric(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.prediction_daily_average),
                    value = money(prediction.averagePerDay),
                )
                PredictionMetric(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.prediction_variable),
                    value = money(prediction.variableTotal),
                )
                PredictionMetric(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.prediction_recurring),
                    value = money(prediction.recurringTotal),
                )
            }
            prediction.historyFrom?.let { from ->
                val locale = LocalConfiguration.current.locales[0]
                val formatter = remember(locale) { DateTimeFormatter.ofPattern("MMM yyyy", locale) }
                Text(
                    text = stringResource(R.string.prediction_history_note, formatter.format(from)),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onPrimaryContainer.copy(alpha = 0.78f),
                )
                val spanDays = prediction.historyTo?.let { to ->
                    ChronoUnit.DAYS.between(from, to).toInt() + 1
                } ?: 0
                if (prediction.historySampleSize < PREDICTION_MIN_HISTORY_SAMPLES ||
                    spanDays < PREDICTION_MIN_HISTORY_DAYS
                ) {
                    Text(
                        text = stringResource(
                            R.string.prediction_low_data,
                            PREDICTION_MIN_HISTORY_MONTHS,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun PredictionExplanationCard(
    prediction: SpendingPrediction,
    money: (BigDecimal) -> String,
) {
    val colors = MaterialTheme.colorScheme
    val explanation = prediction.explanation
    var expanded by rememberSaveable { mutableStateOf(false) }
    val trendText = if (explanation.trendPercent == 0) {
        stringResource(R.string.prediction_trend_flat)
    } else {
        signedPercent(explanation.trendPercent)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = featureCardShape,
        colors = featureCardColors(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_analytics),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.primary,
                )
                Text(
                    text = stringResource(R.string.prediction_explanation_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    painter = painterResource(
                        if (expanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant,
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(motionDuration(180))) + fadeIn(tween(motionDuration(180))),
                exit = shrinkVertically(tween(motionDuration(160))) + fadeOut(tween(motionDuration(120))),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.prediction_explanation_recent,
                            money(explanation.recentDailyAverage),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = stringResource(
                            R.string.prediction_explanation_weekday,
                            signedPercent(explanation.weekdayMinPercent),
                            signedPercent(explanation.weekdayMaxPercent),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = stringResource(R.string.prediction_explanation_trend, trendText),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = stringResource(
                            R.string.prediction_explanation_fixed,
                            money(prediction.recurringTotal),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = stringResource(
                            R.string.prediction_explanation_confidence,
                            stringResource(confidenceLabelRes(prediction.confidence)),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (explanation.dayOfMonthAdjusted) {
                        Text(
                            text = stringResource(R.string.prediction_explanation_dom),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (explanation.incomeCycleAdjusted && explanation.incomeDay != null) {
                        Text(
                            text = stringResource(
                                R.string.prediction_explanation_income_cycle,
                                explanation.incomeDay,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (explanation.anomaliesDownweighted > 0) {
                        Text(
                            text = stringResource(
                                R.string.prediction_explanation_anomalies,
                                explanation.anomaliesDownweighted,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

private fun signedPercent(value: Int): String =
    if (value > 0) "+$value%" else "$value%"

@Composable
private fun PredictionDetectedRecurringCard(
    prediction: SpendingPrediction,
    money: (BigDecimal) -> String,
) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("d MMM yyyy", locale) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = featureCardShape,
        colors = featureCardColors(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_autorenew),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.primary,
                )
                Text(
                    text = stringResource(R.string.prediction_detected_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = stringResource(R.string.prediction_detected_note),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            prediction.detectedRecurring.forEach { charge ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(charge.comment, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(
                            text = money(charge.amount),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.prediction_detected_row,
                            cadenceLabel(charge.cadence),
                            formatter.format(charge.nextExpectedDate),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun cadenceLabel(cadence: PredictionRecurringCadence): String = when (cadence) {
    PredictionRecurringCadence.WEEKLY -> stringResource(R.string.prediction_detected_cadence_weekly)
    PredictionRecurringCadence.MONTHLY -> stringResource(R.string.prediction_detected_cadence_monthly)
    PredictionRecurringCadence.QUARTERLY -> stringResource(R.string.prediction_detected_cadence_quarterly)
    PredictionRecurringCadence.SEMI_ANNUAL -> stringResource(R.string.prediction_detected_cadence_semiannual)
    PredictionRecurringCadence.ANNUAL -> stringResource(R.string.prediction_detected_cadence_annual)
}

@Composable
private fun PredictionAccuracyCard(
    accuracy: PredictionAccuracy,
    money: (BigDecimal) -> String,
) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("d MMM yyyy", locale) }
    val errorRounded = accuracy.errorPercent.setScale(0, RoundingMode.HALF_UP).toInt()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = featureCardShape,
        colors = featureCardColors(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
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
                    text = stringResource(R.string.prediction_accuracy_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = stringResource(
                    R.string.prediction_accuracy_line,
                    money(accuracy.predicted),
                    money(accuracy.actual),
                    errorRounded,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = stringResource(
                    R.string.prediction_accuracy_range,
                    formatter.format(accuracy.rangeFrom),
                    formatter.format(accuracy.rangeTo),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PredictionBacktestCard(
    result: PredictionBacktestResult,
    money: (BigDecimal) -> String,
) {
    if (result.samples.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val wape = result.wapePercent
        .setScale(1, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = featureCardShape,
        colors = featureCardColors(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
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
                    text = stringResource(R.string.prediction_backtest_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = stringResource(R.string.prediction_backtest_wape, wape),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.prediction_backtest_bias, money(result.bias)),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = stringResource(R.string.prediction_backtest_coverage, result.intervalCoveragePercent),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = stringResource(R.string.prediction_backtest_samples, result.samples.size),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.prediction_backtest_note),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PredictionBudgetComparison(
    prediction: SpendingPrediction,
    remainingBudget: BigDecimal,
    money: (BigDecimal) -> String,
) {
    val colors = MaterialTheme.colorScheme
    val delta = prediction.total - remainingBudget
    val isOver = delta > BigDecimal.ZERO
    val safeDaily = safeDailySpend(remainingBudget, prediction)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = featureCardShape,
        colors = featureCardColors(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.prediction_budget_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(R.string.prediction_budget_remaining, money(remainingBudget)),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Text(
                text = if (isOver) {
                    stringResource(R.string.prediction_budget_over, money(delta))
                } else {
                    stringResource(R.string.prediction_budget_under, money(delta.negate()))
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isOver) colors.error else colors.primary,
            )
            Text(
                text = stringResource(R.string.prediction_safe_daily, money(safeDaily)),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
            )
            val explanation = prediction.explanation
            if (explanation.completedBudgetPeriods > 0) {
                val riskColor = when (explanation.budgetRisk) {
                    PredictionBudgetRisk.AT_RISK -> colors.error
                    PredictionBudgetRisk.WATCH -> colors.tertiary
                    else -> colors.onSurfaceVariant
                }
                Text(
                    text = stringResource(
                        R.string.prediction_budget_risk_line,
                        explanation.overspentBudgetPeriods,
                        explanation.completedBudgetPeriods,
                        stringResource(budgetRiskLabelRes(explanation.budgetRisk)),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = riskColor,
                )
            }
        }
    }
}

@Composable
private fun budgetRiskLabelRes(risk: PredictionBudgetRisk): Int = when (risk) {
    PredictionBudgetRisk.UNKNOWN -> R.string.prediction_budget_risk_unknown
    PredictionBudgetRisk.ON_TRACK -> R.string.prediction_budget_risk_on_track
    PredictionBudgetRisk.WATCH -> R.string.prediction_budget_risk_watch
    PredictionBudgetRisk.AT_RISK -> R.string.prediction_budget_risk_at_risk
}

@Composable
private fun PredictionMetric(
    modifier: Modifier,
    label: String,
    value: String,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = colors.onPrimaryContainer.copy(alpha = 0.08f),
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onPrimaryContainer.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PredictionCategoryCard(
    prediction: SpendingPrediction,
    money: (BigDecimal) -> String,
) {
    val colors = MaterialTheme.colorScheme
    val maxAmount = prediction.categories.maxOfOrNull { it.amount } ?: BigDecimal.ONE
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = featureCardShape,
        colors = featureCardColors(),
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_label),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.primary,
                )
                Text(
                    text = stringResource(R.string.prediction_categories),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            prediction.categories.forEach { item ->
                val fraction = if (maxAmount > BigDecimal.ZERO) {
                    item.amount.divide(maxAmount, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
                } else {
                    0f
                }
                val animated by animateFloatAsState(
                    targetValue = fraction,
                    animationSpec = tween(motionDuration(420)),
                    label = "prediction_category_bar",
                )
                val share = if (prediction.total > BigDecimal.ZERO) {
                    item.amount.multiply(BigDecimal(100))
                        .divide(prediction.total, 0, RoundingMode.HALF_UP)
                        .toInt()
                } else {
                    0
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(text = categoryEmoji(item.key), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = categoryLabel(item.key),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.prediction_percent, share),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                        Text(
                            text = money(item.amount),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceVariant.copy(alpha = 0.45f)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(animated)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(categoryColor(item.key, colors.primary, colors.secondary)),
                        )
                    }
                }
            }
        }
    }
}

private fun categoryColor(key: CategoryKey, primary: Color, secondary: Color): Color = when (key) {
    is CategoryKey.BuiltIn -> when (key.category) {
        SpendCategory.BILLS -> secondary
        else -> primary
    }
    is CategoryKey.Custom -> primary
}

@Composable
private fun PredictionDayCard(
    prediction: SpendingPrediction,
    money: (BigDecimal) -> String,
) {
    val colors = MaterialTheme.colorScheme
    val maxDay = prediction.days.maxOfOrNull { it.amount } ?: BigDecimal.ONE
    var expandedDay by rememberSaveable { mutableLongStateOf(-1L) }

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
                        painter = painterResource(R.drawable.ic_equalizer),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = colors.primary,
                    )
                    Text(
                        text = stringResource(R.string.prediction_daily),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PredictionLegendDot(colors.primary, stringResource(R.string.prediction_variable))
                    PredictionLegendDot(colors.secondary, stringResource(R.string.prediction_recurring))
                }
            }

            val scrollable = prediction.days.size > 14
            val chartModifier = if (scrollable) {
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            } else {
                Modifier.fillMaxWidth()
            }
            Row(
                modifier = chartModifier,
                horizontalArrangement = if (scrollable) Arrangement.spacedBy(6.dp) else Arrangement.spacedBy(0.dp),
            ) {
                prediction.days.forEach { day ->
                    PredictionDayBar(
                        day = day,
                        maxDay = maxDay,
                        modifier = if (scrollable) Modifier.width(18.dp) else Modifier.weight(1f),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                prediction.days.forEach { day ->
                    val expanded = expandedDay == day.date.toEpochDay()
                    PredictionDayRow(
                        day = day,
                        expanded = expanded,
                        money = money,
                        onClick = {
                            val epoch = day.date.toEpochDay()
                            expandedDay = if (expandedDay == epoch) -1L else epoch
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PredictionLegendDot(color: Color, label: String) {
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
private fun PredictionDayBar(
    day: PredictionDay,
    maxDay: BigDecimal,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val totalTarget = if (maxDay > BigDecimal.ZERO) {
        day.amount.divide(maxDay, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val recurringTarget = if (maxDay > BigDecimal.ZERO) {
        day.recurring.divide(maxDay, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val duration = motionDuration(450)
    val animatedTotal by animateFloatAsState(
        targetValue = totalTarget,
        animationSpec = tween(duration),
        label = "prediction_day_total_anim",
    )
    val animatedRecurring by animateFloatAsState(
        targetValue = recurringTarget,
        animationSpec = tween(duration),
        label = "prediction_day_recurring_anim",
    )
    val variableFraction = (animatedTotal - animatedRecurring).coerceAtLeast(0f)
    val locale = LocalConfiguration.current.locales[0]
    val dayLabel = remember(day.date, locale) { day.date.dayOfMonth.toString() }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .width(10.dp)
                .height(88.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(colors.surfaceVariant.copy(alpha = 0.35f)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(88.dp * animatedTotal.coerceAtLeast(if (day.amount > BigDecimal.ZERO) 0.03f else 0f)),
                verticalArrangement = Arrangement.Bottom,
            ) {
                if (animatedRecurring > 0f) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(animatedRecurring)
                            .background(colors.secondary),
                    )
                }
                if (variableFraction > 0f) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(variableFraction)
                            .background(colors.primary),
                    )
                }
            }
        }
        Text(
            text = dayLabel,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun PredictionDayRow(
    day: PredictionDay,
    expanded: Boolean,
    money: (BigDecimal) -> String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("EEE, d MMM", locale) }
    val dateLabel = formatter.format(day.date)
    Surface(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainer,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (day.recurring > BigDecimal.ZERO) colors.secondaryContainer else colors.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = day.date.dayOfMonth.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (day.recurring > BigDecimal.ZERO) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            R.string.prediction_day_split,
                            money(day.variable),
                            money(day.recurring),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = money(day.amount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Icon(
                    painter = painterResource(
                        if (expanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant,
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(motionDuration(180))) + fadeIn(tween(motionDuration(180))),
                exit = shrinkVertically(tween(motionDuration(160))) + fadeOut(tween(motionDuration(120))),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    day.categories.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(categoryEmoji(item.key), style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = categoryLabel(item.key),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = money(item.amount),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PredictionEmptyState(messageRes: Int = R.string.prediction_empty) {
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
                        painter = painterResource(R.drawable.ic_analytics),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = stringResource(messageRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun categoryLabel(key: CategoryKey): String = when (key) {
    is CategoryKey.BuiltIn -> stringResource(key.category.labelRes)
    is CategoryKey.Custom -> key.name
}

private fun categoryEmoji(key: CategoryKey): String = when (key) {
    is CategoryKey.BuiltIn -> key.category.emoji
    is CategoryKey.Custom -> SpendCategory.DEFAULT_EMOJI
}

@Composable
private fun predictionRangeLabel(range: PredictionRange): String {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("d MMM", locale) }
    return "${formatter.format(range.from)} – ${formatter.format(range.to)}"
}
