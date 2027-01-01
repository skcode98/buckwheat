package com.danilkinkin.buckwheat.prediction

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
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
    val spends: List<com.danilkinkin.buckwheat.data.entities.Transaction>,
    val archived: List<com.danilkinkin.buckwheat.data.entities.ArchivedTransaction>,
    val transactions: List<com.danilkinkin.buckwheat.data.entities.Transaction>,
)

private object BacktestCache {
    private var key: BacktestCacheKey? = null
    private var result: PredictionBacktestResult? = null
    fun get(key: BacktestCacheKey): PredictionBacktestResult? = if (key == this.key) result else null
    fun put(key: BacktestCacheKey, value: PredictionBacktestResult) { this.key = key; result = value }
}

@Composable
internal fun SpendingPredictionSheet(model: SpendsViewModel, onBack: () -> Unit) {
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
    var selectedDayEpoch by rememberSaveable { mutableLongStateOf(today.plusDays(1).toEpochDay()) }

    val finishDate = finishPeriodDate?.toLocalDate()
    val remainingPeriodRange = resolvePredictionRange(PredictionPeriod.REST_OF_PERIOD, today, finishDate)
    val prediction = remember(
        activeSpends, archived, activeTransactions, recurringTemplates, pendingRecurring,
        budgetPeriods, today, period, lookback, finishDate, customStart, customEnd,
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

    LaunchedEffect(prediction?.range) {
        val first = prediction?.days?.firstOrNull()?.date ?: return@LaunchedEffect
        val selected = LocalDate.ofEpochDay(selectedDayEpoch)
        if (prediction.days.none { it.date == selected }) selectedDayEpoch = first.toEpochDay()
    }

    LaunchedEffect(prediction, activeSpends, archived, today) {
        lastAccuracy = withContext(Dispatchers.IO) {
            prediction?.let { current ->
                accuracyStore.recordAndEvaluate(current, activeSpends, archived, today)
            } ?: accuracyStore.latestAccuracy()
        }
    }

    LaunchedEffect(prediction != null, activeSpends, archived, activeTransactions, today, lookback) {
        if (prediction == null) { backtest = null; return@LaunchedEffect }
        val cacheKey = BacktestCacheKey(today, lookback, activeSpends.toList(), archived.toList(), activeTransactions.toList())
        val cached = BacktestCache.get(cacheKey)
        if (cached != null) { backtest = cached; return@LaunchedEffect }
        backtest = null
        val computed = withContext(Dispatchers.Default) {
            runPredictionBacktest(activeSpends, archived, today, lookback, 30, 4, 30, activeTransactions)
        }
        BacktestCache.put(cacheKey, computed)
        backtest = computed
    }

    fun money(value: BigDecimal) = numberFormat(context, value, currency, exact = true)

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = LocalBottomSheetScrollState.current.topPadding, bottom = LocalWindowInsets.current.calculateBottomPadding())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.bill_close))
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.prediction_heading), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.prediction_chart_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        PredictionPeriodSelector(selected = period, onSelect = { periodName = it.name }, restEnabled = remainingPeriodRange != null)
        if (period == PredictionPeriod.CUSTOM) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PredictionDateField(Modifier.weight(1f), stringResource(R.string.prediction_custom_start), customStart) { picker = "start" }
                PredictionDateField(Modifier.weight(1f), stringResource(R.string.prediction_custom_end), customEnd) { picker = "end" }
            }
        }
        PredictionLookbackSelector(selected = lookback, onSelect = { lookbackName = it.name })

        val customRangeInvalid = period == PredictionPeriod.CUSTOM && customEnd < customStart
        if (customRangeInvalid) {
            PredictionEmptyState(R.string.prediction_invalid_range)
        } else if (prediction == null) {
            PredictionEmptyState()
        } else {
            val selectedDay = prediction.days.firstOrNull { it.date == LocalDate.ofEpochDay(selectedDayEpoch) } ?: prediction.days.first()
            PredictionHero(prediction = prediction, money = ::money)
            PredictionCalendarCard(
                prediction = prediction,
                selectedDate = selectedDay.date,
                onSelect = { selectedDayEpoch = it.toEpochDay() },
                money = ::money,
            )
            PredictionDayDetailCard(day = selectedDay, money = ::money)
            PredictionTopPurchasesCard(prediction = prediction, money = ::money)
            val matchesRemainingPeriod = prediction.range == remainingPeriodRange
            if (matchesRemainingPeriod) {
                PredictionBudgetComparison(prediction = prediction, remainingBudget = restBudget, money = ::money)
            }
            PredictionCategoryCard(prediction = prediction, money = ::money)
            PredictionTechnicalDetails(
                prediction = prediction,
                lastAccuracy = lastAccuracy,
                backtest = backtest,
                money = ::money,
            )
        }
    }

    if (picker != null) {
        val initialDate = if (picker == "start") customStart else customEnd
        key(picker) {
            val state = rememberDatePickerState(initialSelectedDateMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            DatePickerDialog(
                onDismissRequest = { picker = null },
                confirmButton = {
                    TextButton(onClick = {
                        state.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            if (picker == "start") customStartDay = picked.toEpochDay() else customEndDay = picked.toEpochDay()
                        }
                        picker = null
                    }) { Text(stringResource(R.string.accept)) }
                },
                dismissButton = { TextButton(onClick = { picker = null }) { Text(stringResource(R.string.cancel)) } },
            ) { DatePicker(state = state) }
        }
    }
}

@Composable
private fun PredictionPeriodSelector(selected: PredictionPeriod, onSelect: (PredictionPeriod) -> Unit, restEnabled: Boolean) {
    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PredictionPeriod.entries.forEach { option ->
            FilterChip(
                selected = selected == option,
                enabled = option != PredictionPeriod.REST_OF_PERIOD || restEnabled,
                onClick = { onSelect(option) },
                shape = CircleShape,
                label = { Text(stringResource(periodLabelRes(option)), maxLines = 1) },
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
private fun PredictionLookbackSelector(selected: PredictionLookback, onSelect: (PredictionLookback) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PredictionLookback.entries.forEach { option ->
            FilterChip(
                modifier = Modifier.weight(1f),
                selected = selected == option,
                onClick = { onSelect(option) },
                shape = CircleShape,
                label = { Text(stringResource(lookbackLabelRes(option)), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, maxLines = 1) },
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
private fun PredictionDateField(modifier: Modifier, label: String, date: LocalDate, onClick: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("dd MMM yyyy", locale) }
    Surface(modifier = modifier.clip(featureCardShape).clickable(onClick = onClick), shape = featureCardShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(R.drawable.ic_calendar), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Column {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatter.format(date), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun PredictionHero(prediction: SpendingPrediction, money: (BigDecimal) -> String) {
    val colors = MaterialTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = colors.primaryContainer)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = CircleShape, color = colors.onPrimaryContainer.copy(alpha = 0.12f)) {
                    Icon(painterResource(R.drawable.ic_analytics), null, Modifier.padding(8.dp).size(18.dp), tint = colors.onPrimaryContainer)
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.prediction_total), style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer)
                    Text(predictionRangeLabel(prediction.range), style = MaterialTheme.typography.bodySmall, color = colors.onPrimaryContainer.copy(alpha = 0.8f))
                }
                Text(stringResource(confidenceLabelRes(prediction.confidence)), style = MaterialTheme.typography.labelMedium, color = colors.onPrimaryContainer.copy(alpha = 0.82f))
            }
            val motion = motionDuration(180)
            val motionOut = motionDuration(120)
            AnimatedContent(targetState = prediction.total, transitionSpec = { fadeIn(tween(motion)) togetherWith fadeOut(tween(motionOut)) }, label = "prediction_total") { amount ->
                Text(money(amount), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold, color = colors.onPrimaryContainer)
            }
            Text(
                stringResource(R.string.prediction_likely_range, money(prediction.lowTotal), money(prediction.highTotal)),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onPrimaryContainer.copy(alpha = 0.86f),
            )
            PredictionMiniBars(prediction = prediction)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PredictionMetric(Modifier.weight(1f), stringResource(R.string.prediction_daily_average), money(prediction.averagePerDay))
                PredictionMetric(Modifier.weight(1f), stringResource(R.string.prediction_variable), money(prediction.variableTotal))
                PredictionMetric(Modifier.weight(1f), stringResource(R.string.prediction_recurring), money(prediction.recurringTotal))
            }
        }
    }
}

@Composable
private fun PredictionMiniBars(prediction: SpendingPrediction) {
    val colors = MaterialTheme.colorScheme
    val days = prediction.days.take(14)
    val max = days.maxOfOrNull { it.amount.toDouble() }?.takeIf { it > 0.0 } ?: 1.0
    Row(Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        days.forEach { day ->
            val ratio = (day.amount.toDouble() / max).toFloat().coerceIn(0.08f, 1f)
            Box(
                Modifier.weight(1f).height((ratio * 56).dp).clip(RoundedCornerShape(6.dp))
                    .background(colors.onPrimaryContainer.copy(alpha = if (day.recurring > BigDecimal.ZERO && day.variable == BigDecimal.ZERO) 0.45f else 0.78f))
            )
        }
    }
}

@Composable
private fun PredictionMetric(modifier: Modifier, label: String, value: String) {
    Surface(modifier = modifier, shape = featureCardShape, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.1f)) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.76f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PredictionCalendarCard(prediction: SpendingPrediction, selectedDate: LocalDate, onSelect: (LocalDate) -> Unit, money: (BigDecimal) -> String) {
    val locale = LocalConfiguration.current.locales[0]
    val dayFmt = remember(locale) { DateTimeFormatter.ofPattern("EEE", locale) }
    val dateFmt = remember(locale) { DateTimeFormatter.ofPattern("d", locale) }
    val monthFmt = remember(locale) { DateTimeFormatter.ofPattern("MMM", locale) }
    Card(modifier = Modifier.fillMaxWidth(), shape = featureCardShape, colors = featureCardColors()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.prediction_pick_day), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.prediction_chart_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                prediction.days.forEach { day ->
                    val selected = day.date == selectedDate
                    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                    val content = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    Surface(
                        modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable { onSelect(day.date) },
                        shape = RoundedCornerShape(16.dp),
                        color = container,
                        tonalElevation = if (selected) 0.dp else 1.dp,
                        border = if (selected) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    ) {
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp).width(52.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(dayFmt.format(day.date), style = MaterialTheme.typography.labelSmall, color = content.copy(alpha = 0.8f), maxLines = 1)
                            Text(dateFmt.format(day.date), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = content)
                            Text(monthFmt.format(day.date), style = MaterialTheme.typography.labelSmall, color = content.copy(alpha = 0.75f), maxLines = 1)
                            Box(Modifier.size(6.dp).clip(CircleShape).background(if (day.amount > BigDecimal.ZERO) MaterialTheme.colorScheme.primary.copy(alpha = if (selected) 0.9f else 0.55f) else Color.Transparent))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PredictionDayDetailCard(day: PredictionDay, money: (BigDecimal) -> String) {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("EEEE, d MMM", locale) }
    Card(modifier = Modifier.fillMaxWidth(), shape = featureCardShape, colors = featureCardColors()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(formatter.format(day.date), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.prediction_estimated_label), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(money(day.amount), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            }
            if (day.purchases.isEmpty()) {
                Text(stringResource(R.string.prediction_no_named_purchases), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                day.purchases.forEach { purchase ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(34.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(categoryEmoji(purchase.category), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(purchase.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (purchase.isRecurring) stringResource(R.string.prediction_purchase_recurring) else stringResource(R.string.prediction_purchase_estimated),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(money(purchase.amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PredictionTopPurchasesCard(prediction: SpendingPrediction, money: (BigDecimal) -> String) {
    val top = remember(prediction) {
        prediction.days.flatMap { it.purchases }
            .groupBy { it.name.lowercase(Locale.getDefault()) to it.category }
            .map { (_, items) ->
                val first = items.first()
                PredictionPurchase(first.name, first.category, items.fold(BigDecimal.ZERO) { a, b -> a + b.amount }, first.isRecurring)
            }
            .sortedByDescending { it.amount }
            .take(5)
    }
    if (top.isEmpty()) return
    Card(modifier = Modifier.fillMaxWidth(), shape = featureCardShape, colors = featureCardColors()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.prediction_top_purchases), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            top.forEach { item ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(item.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(money(item.amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}


@Composable
private fun PredictionBudgetComparison(prediction: SpendingPrediction, remainingBudget: BigDecimal, money: (BigDecimal) -> String) {
    val diff = remainingBudget - prediction.total
    val positive = diff >= BigDecimal.ZERO
    val colors = MaterialTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth(), shape = featureCardShape, colors = featureCardColors()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.prediction_budget_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                if (positive) stringResource(R.string.prediction_budget_under, money(diff.abs()))
                else stringResource(R.string.prediction_budget_over, money(diff.abs())),
                style = MaterialTheme.typography.bodyMedium,
                color = if (positive) colors.primary else colors.error,
                fontWeight = FontWeight.Medium,
            )
            Text(stringResource(R.string.prediction_budget_remaining, money(remainingBudget)), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun PredictionCategoryCard(prediction: SpendingPrediction, money: (BigDecimal) -> String) {
    if (prediction.categories.isEmpty()) return
    Card(modifier = Modifier.fillMaxWidth(), shape = featureCardShape, colors = featureCardColors()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.prediction_categories), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            prediction.categories.take(6).forEach { item ->
                val ratio = if (prediction.total > BigDecimal.ZERO) (item.amount.toDouble() / prediction.total.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(categoryEmoji(item.key), style = MaterialTheme.typography.bodyMedium)
                        Text(categoryLabel(item.key), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(money(item.amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                        Box(Modifier.fillMaxWidth(ratio).height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                    }
                }
            }
        }
    }
}

@Composable
private fun PredictionTechnicalDetails(prediction: SpendingPrediction, lastAccuracy: PredictionAccuracy?, backtest: PredictionBacktestResult?, money: (BigDecimal) -> String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth(), shape = featureCardShape, colors = featureCardColors()) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.prediction_explanation_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.prediction_model_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                }
                Icon(painterResource(if (expanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AnimatedVisibility(visible = expanded, enter = expandVertically(tween(180)) + fadeIn(), exit = shrinkVertically(tween(140)) + fadeOut()) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PredictionExplanationCard(prediction = prediction, money = money, nested = true)
                    lastAccuracy?.let { PredictionAccuracyCard(it, money) }
                    backtest?.takeIf { it.samples.isNotEmpty() }?.let { PredictionBacktestCard(it, money) }
                    if (prediction.detectedRecurring.isNotEmpty()) PredictionDetectedRecurringCard(prediction, money)
                }
            }
        }
    }
}

@Composable
private fun PredictionExplanationCard(prediction: SpendingPrediction, money: (BigDecimal) -> String, nested: Boolean = false) {
    val explanation = prediction.explanation
    val trendText = if (explanation.trendPercent == 0) stringResource(R.string.prediction_trend_flat) else signedPercent(explanation.trendPercent)
    val content = @Composable {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.prediction_explanation_recent, money(explanation.recentDailyAverage)), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.prediction_explanation_weekday, signedPercent(explanation.weekdayMinPercent), signedPercent(explanation.weekdayMaxPercent)), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.prediction_explanation_trend, trendText), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.prediction_explanation_fixed, money(prediction.recurringTotal)), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.prediction_explanation_confidence, stringResource(confidenceLabelRes(prediction.confidence))), style = MaterialTheme.typography.bodySmall)
            if (explanation.dayOfMonthAdjusted) Text(stringResource(R.string.prediction_explanation_dom), style = MaterialTheme.typography.bodySmall)
            if (explanation.incomeCycleAdjusted && explanation.incomeDay != null) Text(stringResource(R.string.prediction_explanation_income_cycle, explanation.incomeDay), style = MaterialTheme.typography.bodySmall)
            if (explanation.anomaliesDownweighted > 0) Text(stringResource(R.string.prediction_explanation_anomalies, explanation.anomaliesDownweighted), style = MaterialTheme.typography.bodySmall)
        }
    }
    if (nested) content() else Card(modifier = Modifier.fillMaxWidth(), shape = featureCardShape, colors = featureCardColors()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.prediction_explanation_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

private fun signedPercent(value: Int): String = if (value > 0) "+$value%" else "$value%"

@Composable
private fun PredictionDetectedRecurringCard(prediction: SpendingPrediction, money: (BigDecimal) -> String) {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("d MMM yyyy", locale) }
    Card(modifier = Modifier.fillMaxWidth(), shape = featureCardShape, colors = featureCardColors()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.prediction_detected_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.prediction_detected_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            prediction.detectedRecurring.forEach { charge ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(charge.comment, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(money(charge.amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Text(stringResource(R.string.prediction_detected_row, cadenceLabel(charge.cadence), formatter.format(charge.nextExpectedDate)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun PredictionAccuracyCard(accuracy: PredictionAccuracy, money: (BigDecimal) -> String) {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("d MMM yyyy", locale) }
    val errorRounded = accuracy.errorPercent.setScale(0, RoundingMode.HALF_UP).toInt()
    Card(modifier = Modifier.fillMaxWidth(), shape = featureCardShape, colors = featureCardColors()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.prediction_accuracy_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.prediction_accuracy_range, formatter.format(accuracy.rangeFrom), formatter.format(accuracy.rangeTo)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.prediction_accuracy_line, money(accuracy.predicted), money(accuracy.actual), errorRounded), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun PredictionBacktestCard(result: PredictionBacktestResult, money: (BigDecimal) -> String) {
    Card(modifier = Modifier.fillMaxWidth(), shape = featureCardShape, colors = featureCardColors()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.prediction_backtest_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.prediction_backtest_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val wape = result.wapePercent?.setScale(0, RoundingMode.HALF_UP)?.toPlainString()?.plus("%") ?: "—"
            Text("${money(result.mae)} · $wape · ${result.intervalCoveragePercent}%", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun PredictionEmptyState(textRes: Int = R.string.prediction_empty) {
    Card(modifier = Modifier.fillMaxWidth(), shape = featureCardShape, colors = featureCardColors()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(R.drawable.ic_info), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(textRes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

private fun predictionRangeLabel(range: PredictionRange): String {
    val locale = Locale.getDefault()
    val sameYear = range.from.year == range.to.year
    val startPattern = if (sameYear) "d MMM" else "d MMM yyyy"
    val endPattern = "d MMM yyyy"
    val start = DateTimeFormatter.ofPattern(startPattern, locale).format(range.from)
    val end = DateTimeFormatter.ofPattern(endPattern, locale).format(range.to)
    return "$start – $end"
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

