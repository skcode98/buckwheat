package com.danilkinkin.buckwheat.prediction

import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.categories.offlineClassify
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.archivedWithoutActiveCopies
import com.danilkinkin.buckwheat.data.entities.phaseAnchor
import com.danilkinkin.buckwheat.data.entities.resolvedNextPaymentDate
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.data.recurring.RecurringCadence
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.sqrt

enum class PredictionLookback(val months: Int?) {
    SIX(6),
    TWELVE(12),
    SIXTEEN(16),
    TWENTY_FOUR(24),
    ALL(null),
}

enum class PredictionPeriod {
    NEXT_30_DAYS,
    REST_OF_PERIOD,
    NEXT_MONTH,
    CUSTOM,
}

enum class PredictionConfidence {
    LOW,
    MEDIUM,
    HIGH,
}

enum class PredictionRecurringCadence {
    WEEKLY,
    MONTHLY,
    QUARTERLY,
    SEMI_ANNUAL,
    ANNUAL,
}

enum class PredictionBudgetRisk {
    UNKNOWN,
    ON_TRACK,
    WATCH,
    AT_RISK,
}

data class PredictionRange(val from: LocalDate, val to: LocalDate)

data class PredictionCategoryAmount(
    val key: CategoryKey,
    val amount: BigDecimal,
)

data class PredictionPurchase(
    val name: String,
    val category: CategoryKey,
    val amount: BigDecimal,
    val isRecurring: Boolean,
)

data class PredictionDay(
    val date: LocalDate,
    val amount: BigDecimal,
    val variable: BigDecimal,
    val recurring: BigDecimal,
    val categories: List<PredictionCategoryAmount>,
    val purchases: List<PredictionPurchase> = emptyList(),
)

data class DetectedRecurringCharge(
    val comment: String,
    val category: CategoryKey,
    val cadence: PredictionRecurringCadence,
    val amount: BigDecimal,
    val nextExpectedDate: LocalDate,
    val occurrences: Int,
)

data class PredictionExplanation(
    val recentDailyAverage: BigDecimal,
    val weekdayMinPercent: Int,
    val weekdayMaxPercent: Int,
    val trendPercent: Int,
    val dayOfMonthAdjusted: Boolean,
    val incomeDay: Int?,
    val incomeCycleAdjusted: Boolean,
    val anomaliesDownweighted: Int = 0,
    val completedBudgetPeriods: Int = 0,
    val overspentBudgetPeriods: Int = 0,
    val budgetRisk: PredictionBudgetRisk = PredictionBudgetRisk.UNKNOWN,
)

data class PredictionBacktestSample(
    val origin: LocalDate,
    val range: PredictionRange,
    val predicted: BigDecimal,
    val actual: BigDecimal,
    val low: BigDecimal,
    val high: BigDecimal,
)

data class PredictionBacktestResult(
    val samples: List<PredictionBacktestSample>,
    val mae: BigDecimal,
    val wapePercent: BigDecimal?,
    val bias: BigDecimal,
    val intervalCoveragePercent: Int,
)

data class SpendingPrediction(
    val range: PredictionRange,
    val lookback: PredictionLookback,
    val period: PredictionPeriod,
    val days: List<PredictionDay>,
    val categories: List<PredictionCategoryAmount>,
    val total: BigDecimal,
    val variableTotal: BigDecimal,
    val recurringTotal: BigDecimal,
    val averagePerDay: BigDecimal,
    val historyFrom: LocalDate?,
    val historyTo: LocalDate?,
    val historySampleSize: Int,
    val lowTotal: BigDecimal,
    val highTotal: BigDecimal,
    val confidence: PredictionConfidence,
    val explanation: PredictionExplanation,
    val detectedRecurring: List<DetectedRecurringCharge>,
) {
    val hasVariableHistory: Boolean get() = historyFrom != null
}

const val PREDICTION_MIN_HISTORY_MONTHS = 3
const val PREDICTION_MIN_HISTORY_DAYS = 90
const val PREDICTION_MIN_HISTORY_SAMPLES = 8

// Recent behaviour matters more, while older data still gives weekday/category context.
private const val HALF_LIFE_DAYS = 120.0
// Pseudo-days used to shrink weekday frequency and amount toward the user's overall pattern.
private const val WEEKDAY_FREQUENCY_PRIOR = 2.0
private const val WEEKDAY_AMOUNT_PRIOR = 1.5
private const val CATEGORY_PRIOR_DAYS = 7.0
// Day-of-month effects need substantial history before overriding normal spending.
private const val DAY_OF_MONTH_PRIOR = 6.0
private const val DAY_OF_MONTH_MIN_SPAN_DAYS = 180
private const val DAY_OF_MONTH_MIN_SPEND_DAYS = 10
// Small, capped weekly trend so the forecast reacts without extrapolating wildly.
private const val TREND_MIN_SPAN_DAYS = PREDICTION_MIN_HISTORY_DAYS
private const val TREND_MIN_WEEKS = 10
private const val TREND_DAMPING = 0.5
private const val TREND_MIN_FACTOR = 0.85
private const val TREND_MAX_FACTOR = 1.18
// Income-cycle split (before vs after payday); heavily shrunk toward neutral.
private const val INCOME_CYCLE_PRIOR = 6.0
private const val INCOME_CYCLE_MIN_DAYS = 60
private const val INCOME_CYCLE_MIN_INCOME_ROWS = 2
private const val INCOME_CYCLE_MIN_FACTOR = 0.65
private const val INCOME_CYCLE_MAX_FACTOR = 1.50
// Recurring detection is suggestion-only and intentionally conservative.
private const val RECURRING_DETECT_LOOKBACK_MONTHS = 24L
private const val RECURRING_DETECT_MIN_OCCURRENCES = 3
private const val RECURRING_DETECT_AMOUNT_TOLERANCE = 0.25
// Empirical 20-80% residual band, scaled for multi-day aggregation.
private const val RANGE_LOW_QUANTILE = 0.10
private const val RANGE_HIGH_QUANTILE = 0.90
// Anomaly-aware history weighting: extreme days are capped instead of dominating the mean.
private const val ANOMALY_MIN_WEEKDAY_SAMPLES = 3
private const val ANOMALY_DAILY_FACTOR = 2.0
private const val ANOMALY_MONTHLY_FACTOR = 2.0
// Budget-compliance risk only uses completed, non-imported budget periods.
private const val BUDGET_RISK_WATCH_UTILIZATION = 0.85
private const val BUDGET_RISK_AT_RISK_UTILIZATION = 1.0
private const val BUDGET_RISK_SPREAD_AT_RISK = 1.15
private const val BUDGET_RISK_SPREAD_WATCH = 1.07

private const val MIN_WEEKDAY_FACTOR = 0.55
private const val MAX_WEEKDAY_FACTOR = 1.65
private const val MIN_DAY_OF_MONTH_FACTOR = 0.75
private const val MAX_DAY_OF_MONTH_FACTOR = 1.30

private val WHITESPACE = Regex("\\s+")

private data class OccKey(val templateId: Int, val date: LocalDate)

private data class HistoryDay(
    val date: LocalDate,
    val amount: Double,
    val weight: Double,
)

private data class WeekBucket(
    var weight: Double = 0.0,
    var weightedAmount: Double = 0.0,
    var weightedAge: Double = 0.0,
)

private data class WeightedValue(
    val value: Double,
    val weight: Double,
)

private data class AnomalyAdjustment(
    val adjustedByDay: Map<LocalDate, Double>,
    val adjustedDays: Int,
)

private fun medianValue(sorted: List<Double>): Double = when {
    sorted.isEmpty() -> 0.0
    sorted.size % 2 == 1 -> sorted[sorted.size / 2]
    else -> (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
}

private fun computeAnomalyAdjustment(
    variableRows: List<Transaction>,
    historyByDay: Map<LocalDate, Double>,
    today: LocalDate,
): AnomalyAdjustment {
    if (historyByDay.isEmpty()) return AnomalyAdjustment(emptyMap(), 0)
    val allByDay = mutableMapOf<LocalDate, Double>()
    val dayValues = mutableMapOf<LocalDate, MutableList<Double>>()
    variableRows.forEach { tx ->
        val date = tx.date.toLocalDate()
        val value = tx.value.toDouble()
        allByDay[date] = (allByDay[date] ?: 0.0) + value
        dayValues.getOrPut(date) { mutableListOf() }.add(value)
    }
    val currentMonthStart = today.withDayOfMonth(1)
    val monthlyTotals = mutableMapOf<LocalDate, Double>()
    allByDay.forEach { (date, amount) ->
        val monthStart = date.withDayOfMonth(1)
        if (monthStart.isBefore(currentMonthStart)) {
            monthlyTotals[monthStart] = (monthlyTotals[monthStart] ?: 0.0) + amount
        }
    }
    val monthlyValues = monthlyTotals.values.filter { it > 0.0 }.sorted()
    val hasMonthlyStats = monthlyValues.size >= 2
    val monthlyMean = if (monthlyValues.isNotEmpty()) monthlyValues.average() else 0.0
    val monthlyMedian = medianValue(monthlyValues)
    val bigTicketThreshold = if (hasMonthlyStats && monthlyMean > 0.0) {
        maxOf(monthlyMedian * ANOMALY_MONTHLY_FACTOR, monthlyMean)
    } else {
        Double.MAX_VALUE
    }
    val groupedWeekdays = mutableMapOf<DayOfWeek, MutableList<Pair<LocalDate, Double>>>()
    allByDay.forEach { (date, amount) ->
        if (amount > 0.0) groupedWeekdays.getOrPut(date.dayOfWeek) { mutableListOf() }.add(date to amount)
    }
    fun localWeekdayMedian(date: LocalDate): Double? {
        val nearby = groupedWeekdays[date.dayOfWeek].orEmpty()
            .filter { (other, _) -> abs(ChronoUnit.DAYS.between(other, date)) <= 30L }
            .map { it.second }
            .sorted()
        return if (nearby.size >= ANOMALY_MIN_WEEKDAY_SAMPLES) medianValue(nearby) else null
    }
    val adjusted = mutableMapOf<LocalDate, Double>()
    var adjustedDays = 0
    historyByDay.forEach { (date, amount) ->
        if (amount <= 0.0) return@forEach
        var cap = amount
        var anomaly = false
        val weekdayCap = localWeekdayMedian(date)
        if (weekdayCap != null && weekdayCap > 0.0 && amount > weekdayCap * ANOMALY_DAILY_FACTOR) {
            cap = minOf(cap, weekdayCap * ANOMALY_DAILY_FACTOR)
            anomaly = true
        }
        if (hasMonthlyStats && monthlyMean > 0.0 && amount > monthlyMean) {
            cap = minOf(cap, monthlyMean)
            anomaly = true
        }
        val dayTransactions = dayValues[date].orEmpty()
        if (hasMonthlyStats && dayTransactions.any { it > bigTicketThreshold }) {
            cap = minOf(cap, maxOf(bigTicketThreshold, monthlyMean))
            anomaly = true
        }
        if (anomaly && cap < amount) {
            adjusted[date] = cap
            adjustedDays++
        }
    }
    return AnomalyAdjustment(adjusted, adjustedDays)
}

private fun computeBudgetRisk(
    budgetPeriods: List<BudgetPeriod>,
    recorded: List<Transaction>,
    today: LocalDate,
): Triple<Int, Int, PredictionBudgetRisk> {
    val completed = budgetPeriods.filter { period ->
        !period.isImported &&
            period.budget > BigDecimal.ZERO &&
            period.startDate.toLocalDate() <= period.finishDate.toLocalDate() &&
            period.finishDate.toLocalDate().isBefore(today)
    }
    if (completed.isEmpty()) return Triple(0, 0, PredictionBudgetRisk.UNKNOWN)
    val spendByDay = mutableMapOf<LocalDate, BigDecimal>()
    recorded.forEach { tx ->
        val date = tx.date.toLocalDate()
        spendByDay[date] = (spendByDay[date] ?: BigDecimal.ZERO) + tx.value
    }
    var overspentCount = 0
    val utilizations = mutableListOf<Double>()
    completed.forEach { period ->
        val start = period.startDate.toLocalDate()
        val finish = period.finishDate.toLocalDate()
        val periodSpend = spendByDay
            .filterKeys { !it.isBefore(start) && !it.isAfter(finish) }
            .values
            .fold(BigDecimal.ZERO) { acc, value -> acc + value }
            .let { actual -> if (actual > BigDecimal.ZERO) actual else period.totalSpent }
        val utilization = periodSpend.toDouble() / period.budget.toDouble()
        utilizations += utilization
        if (periodSpend > period.budget) overspentCount++
    }
    val averageUtilization = utilizations.average()
    val overspentRatio = overspentCount.toDouble() / completed.size
    val risk = when {
        overspentRatio >= 0.5 || averageUtilization >= BUDGET_RISK_AT_RISK_UTILIZATION -> PredictionBudgetRisk.AT_RISK
        overspentCount > 0 || averageUtilization >= BUDGET_RISK_WATCH_UTILIZATION -> PredictionBudgetRisk.WATCH
        else -> PredictionBudgetRisk.ON_TRACK
    }
    return Triple(completed.size, overspentCount, risk)
}

private fun Transaction.isUsableSpend(): Boolean =
    type == TransactionType.SPENT && !isDeleted && !isBudgetMarker && value > BigDecimal.ZERO

private data class NameIndex(
    val displayByCanonical: Map<String, String>,
    val canonicalByAlias: Map<String, String>,
) {
    fun canonicalKey(raw: String): String {
        val normalized = normalizePatternName(raw)
        return canonicalByAlias[normalized] ?: normalized
    }

    fun display(raw: String): String {
        val key = canonicalKey(raw)
        return displayByCanonical[key] ?: raw.trim()
    }
}

private fun normalizePatternName(raw: String): String {
    val normalized = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        .trim()
        .lowercase()
        .replace(WHITESPACE, " ")
    val collapsed = normalized.replace(Regex("([!?.,-])\\1+"), "$1")
    return collapsed.replace(Regex("[!?.,-]+$"), "").trim()
}

private fun levenshteinDistance(first: String, second: String): Int {
    if (first == second) return 0
    if (first.isEmpty()) return second.length
    if (second.isEmpty()) return first.length
    var previous = IntArray(second.length + 1) { it }
    var current = IntArray(second.length + 1)
    for (i in 1..first.length) {
        current[0] = i
        for (j in 1..second.length) {
            val cost = if (first[i - 1] == second[j - 1]) 0 else 1
            current[j] = minOf(
                current[j - 1] + 1,
                previous[j] + 1,
                previous[j - 1] + cost,
            )
        }
        val swap = previous
        previous = current
        current = swap
    }
    return previous[second.length]
}

private fun buildNameIndex(names: List<String>): NameIndex {
    val counts = linkedMapOf<String, Pair<String, Int>>()
    names.forEach { raw ->
        val key = normalizePatternName(raw)
        if (key.isBlank()) return@forEach
        val display = raw.trim()
        val existing = counts[key]
        counts[key] = if (existing == null) display to 1 else existing.first to (existing.second + 1)
    }
    val ordered = counts.entries.sortedWith(
        compareByDescending<Map.Entry<String, Pair<String, Int>>> { it.value.second }.thenBy { it.key }
    )
    val canonicals = mutableListOf<String>()
    val displayByCanonical = linkedMapOf<String, String>()
    val canonicalByAlias = linkedMapOf<String, String>()
    ordered.forEach { (key, value) ->
        val (display, _) = value
        val match = canonicals.firstOrNull { candidate ->
            if (key.length < 4 || candidate.length < 4) {
                false
            } else {
                val maxDistance = if (minOf(key.length, candidate.length) <= 4) 1 else 2
                levenshteinDistance(key, candidate) <= maxDistance
            }
        }
        val canonical = match ?: key
        if (match == null) {
            canonicals += key
            displayByCanonical[key] = display
        }
        canonicalByAlias[key] = canonical
    }
    return NameIndex(displayByCanonical, canonicalByAlias)
}

private fun resolveCategoryKey(
    category: String?,
    comment: String,
    categoryIndex: NameIndex,
): CategoryKey {
    if (!category.isNullOrBlank()) {
        SpendCategory.fromStored(category)?.let { return CategoryKey.BuiltIn(it) }
        return CategoryKey.Custom(categoryIndex.display(category))
    }
    return CategoryKey.BuiltIn(offlineClassify(comment))
}

private fun Transaction.categoryKey(categoryIndex: NameIndex): CategoryKey =
    resolveCategoryKey(category, comment, categoryIndex)

private fun dayWeight(ageDays: Long): Double =
    Math.pow(0.5, ageDays.toDouble() / HALF_LIFE_DAYS)

private fun weightedQuantile(values: List<WeightedValue>, quantile: Double): Double {
    if (values.isEmpty()) return 0.0
    val sorted = values.sortedBy { it.value }
    val total = sorted.sumOf { it.weight }
    if (total <= 0.0) return 0.0
    val target = total * quantile.coerceIn(0.0, 1.0)
    var cumulative = 0.0
    sorted.forEach { item ->
        cumulative += item.weight
        if (cumulative >= target) return item.value
    }
    return sorted.last().value
}

private fun allocateDailyCents(values: List<BigDecimal>): List<BigDecimal> {
    if (values.isEmpty()) return emptyList()
    val rawTotal = values.fold(BigDecimal.ZERO) { acc, value -> acc + value }
    val targetCents = rawTotal.movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
    val floors = values.map { value ->
        value.movePointRight(2).setScale(0, RoundingMode.FLOOR).toLong()
    }
    val cents = floors.toMutableList()
    var remainder = targetCents - floors.sum()
    val order = values.indices.sortedWith(
        compareByDescending<Int> { index ->
            values[index].movePointRight(2) - BigDecimal(floors[index])
        }.thenBy { it }
    )
    var cursor = 0
    while (remainder > 0 && order.isNotEmpty()) {
        val index = order[cursor % order.size]
        cents[index] = cents[index] + 1
        remainder--
        cursor++
    }
    return cents.map { value -> BigDecimal(value).movePointLeft(2).setScale(2, RoundingMode.HALF_UP) }
}

private fun allocateCents(
    total: BigDecimal,
    weights: Map<CategoryKey, BigDecimal>,
): Map<CategoryKey, BigDecimal> {
    if (total <= BigDecimal.ZERO) return emptyMap()
    val active = weights.filterValues { it > BigDecimal.ZERO }
    if (active.isEmpty()) return mapOf(CategoryKey.BuiltIn(SpendCategory.OTHER) to total.setScale(2, RoundingMode.HALF_UP))
    val totalCents = total.movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
    val weightTotal = active.values.fold(BigDecimal.ZERO) { acc, value -> acc + value }
    val raw = active.mapValues { (_, weight) ->
        weight.multiply(BigDecimal(totalCents)).divide(weightTotal, 6, RoundingMode.HALF_UP)
    }
    val floor = raw.mapValues { (_, value) -> value.setScale(0, RoundingMode.FLOOR).toLong() }
    var remainder = totalCents - floor.values.sum()
    val order = active.keys.sortedWith(
        compareByDescending<CategoryKey> { raw.getValue(it) - BigDecimal(floor.getValue(it)) }
            .thenBy { it.sortKey() }
    )
    val cents = floor.toMutableMap()
    var index = 0
    while (remainder > 0 && order.isNotEmpty()) {
        val key = order[index % order.size]
        cents[key] = cents.getValue(key) + 1
        remainder--
        index++
    }
    return cents.mapValues { (_, value) -> BigDecimal(value).movePointLeft(2).setScale(2, RoundingMode.HALF_UP) }
}

internal fun CategoryKey.sortKey(): String = when (this) {
    is CategoryKey.BuiltIn -> "0:${category.name}"
    is CategoryKey.Custom -> "1:$name"
}

private fun RecurringCadence.toPredictionCadence(): PredictionRecurringCadence = when (this) {
    RecurringCadence.Weekly -> PredictionRecurringCadence.WEEKLY
    RecurringCadence.Monthly -> PredictionRecurringCadence.MONTHLY
    RecurringCadence.Quarterly -> PredictionRecurringCadence.QUARTERLY
    RecurringCadence.SemiAnnual -> PredictionRecurringCadence.SEMI_ANNUAL
    RecurringCadence.Annual -> PredictionRecurringCadence.ANNUAL
    else -> PredictionRecurringCadence.MONTHLY
}

private fun PredictionRecurringCadence.toCadence(): RecurringCadence = when (this) {
    PredictionRecurringCadence.WEEKLY -> RecurringCadence.Weekly
    PredictionRecurringCadence.MONTHLY -> RecurringCadence.Monthly
    PredictionRecurringCadence.QUARTERLY -> RecurringCadence.Quarterly
    PredictionRecurringCadence.SEMI_ANNUAL -> RecurringCadence.SemiAnnual
    PredictionRecurringCadence.ANNUAL -> RecurringCadence.Annual
}

private fun detectRecurringCharges(
    recordedSpends: List<Transaction>,
    recurringTemplates: List<RecurringTemplate>,
    today: LocalDate,
    merchantIndex: NameIndex,
    categoryIndex: NameIndex,
): List<DetectedRecurringCharge> {
    val knownTemplateKeys = recurringTemplates
        .map { merchantIndex.canonicalKey(it.comment) }
        .filter { it.isNotBlank() }
        .toSet()
    val cutoff = today.minusMonths(RECURRING_DETECT_LOOKBACK_MONTHS)
    val candidates = recordedSpends.filter { tx ->
        val date = tx.date.toLocalDate()
        tx.recurringTemplateId == null &&
            tx.comment.isNotBlank() &&
            !date.isBefore(cutoff) &&
            date.isBefore(today)
    }
    return candidates
        .groupBy { merchantIndex.canonicalKey(it.comment) }
        .mapNotNull { (key, rows) ->
            if (key.isBlank() || key in knownTemplateKeys) return@mapNotNull null
            val byDate = rows
                .groupBy { it.date.toLocalDate() }
                .mapValues { (_, dayRows) -> dayRows.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value } }
                .toSortedMap()
            val dates = byDate.keys.toList()
            if (dates.size < RECURRING_DETECT_MIN_OCCURRENCES) return@mapNotNull null
            val gaps = dates.zipWithNext { first, second -> ChronoUnit.DAYS.between(first, second) }
            val cadence = RecurringCadence.bestFit(gaps) ?: return@mapNotNull null
            if (cadence.isStale(dates.last(), today)) return@mapNotNull null
            val amounts = byDate.values.sorted()
            val median = amounts[amounts.size / 2]
            if (median <= BigDecimal.ZERO) return@mapNotNull null
            val tolerance = median.multiply(BigDecimal.valueOf(RECURRING_DETECT_AMOUNT_TOLERANCE))
            val consistentCount = rows.count { tx -> tx.value.subtract(median).abs() <= tolerance }
            if (consistentCount * 4 < rows.size * 3) return@mapNotNull null
            val dominantCategory = rows
                .groupBy { it.categoryKey(categoryIndex) }
                .maxByOrNull { it.value.size }
                ?.key
                ?: CategoryKey.BuiltIn(offlineClassify(rows.first().comment))
            val lastDate = dates.last()
            DetectedRecurringCharge(
                comment = merchantIndex.display(rows.first().comment),
                category = dominantCategory,
                cadence = cadence.toPredictionCadence(),
                amount = median.setScale(2, RoundingMode.HALF_UP),
                nextExpectedDate = cadence.nextOccurrence(lastDate, today),
                occurrences = dates.size,
            )
        }
        .sortedWith(compareByDescending<DetectedRecurringCharge> { it.amount }.thenBy { it.comment })
}

private fun LocalDate.isAfterPayday(incomeDay: Int): Boolean {
    val payday = incomeDay.coerceIn(1, lengthOfMonth())
    return dayOfMonth >= payday
}

/**
 * Resolves a forward-looking prediction window. The window starts today (never in the past).
 */
fun resolvePredictionRange(
    period: PredictionPeriod,
    today: LocalDate,
    finishDate: LocalDate? = null,
    customStart: LocalDate? = null,
    customEnd: LocalDate? = null,
): PredictionRange? {
    val startAnchor = today
    return when (period) {
        PredictionPeriod.NEXT_30_DAYS -> PredictionRange(startAnchor, today.plusDays(29))
        PredictionPeriod.REST_OF_PERIOD -> {
            val finish = finishDate ?: return null
            if (finish.isBefore(startAnchor)) null else PredictionRange(startAnchor, finish)
        }
        PredictionPeriod.NEXT_MONTH -> {
            val start = today.withDayOfMonth(1).plusMonths(1)
            PredictionRange(start, start.withDayOfMonth(start.lengthOfMonth()))
        }
        PredictionPeriod.CUSTOM -> {
            val start = maxOf(customStart ?: startAnchor, startAnchor)
            val end = customEnd ?: start
            if (end.isBefore(start)) null else PredictionRange(start, end)
        }
    }
}

/**
 * Safe daily variable allowance after reserving the forecast (including fixed bills).
 */
fun safeDailySpend(
    remainingBudget: BigDecimal,
    prediction: SpendingPrediction,
): BigDecimal {
    val leftover = remainingBudget.subtract(prediction.total)
    val positiveLeftover = if (leftover < BigDecimal.ZERO) BigDecimal.ZERO else leftover
    return positiveLeftover.divide(
        BigDecimal(prediction.days.size.coerceAtLeast(1)),
        2,
        RoundingMode.HALF_UP,
    )
}

/**
 * Deterministic, data-only spending prediction.
 *
 * Variable spending is learned from completed history before [today]:
 * - exponential recency weighting gives recent behaviour more influence
 * - a frequency model estimates spend-day probability separately from spend-day size
 * - weekday factors are shrunk toward the user's overall pattern when samples are sparse
 * - a capped weekly trend reacts to sustained increases/decreases without wild extrapolation
 * - heavily shrunk day-of-month factors capture salary/payday spending cycles
 * - income dates add a before/after payday split when income history is available
 * - category shares are recency-weighted and smoothed across weekdays
 * - recurring templates are forecast separately on their cadence dates and removed from
 *   variable history so they are never double-counted
 * - repeating unlinked merchants are detected from history as suggestions and treated as
 *   fixed for this forecast only; they are never persisted as templates here
 *
 * Returns null when the range is invalid or there is neither history nor recurring data.
 */
fun predictSpending(
    activeSpends: List<Transaction>,
    archivedTransactions: List<ArchivedTransaction>,
    recurringTemplates: List<RecurringTemplate>,
    pendingRecurringCharges: List<Transaction>,
    today: LocalDate,
    period: PredictionPeriod,
    lookback: PredictionLookback = PredictionLookback.TWELVE,
    finishDate: LocalDate? = null,
    customStart: LocalDate? = null,
    customEnd: LocalDate? = null,
    activeTransactions: List<Transaction> = emptyList(),
    budgetPeriods: List<BudgetPeriod> = emptyList(),
): SpendingPrediction? {
    val range = resolvePredictionRange(period, today, finishDate, customStart, customEnd) ?: return null
    val archived = archivedWithoutActiveCopies(activeSpends, archivedTransactions.map { it.toTransaction() })
    val recorded = (activeSpends + archived).filter { it.isUsableSpend() }
    val categoryIndex = buildNameIndex(
        recorded.mapNotNull { it.category } +
            recurringTemplates.mapNotNull { it.category } +
            pendingRecurringCharges.mapNotNull { it.category }
    )
    val merchantIndex = buildNameIndex(
        recorded.map { it.comment } +
            recurringTemplates.map { it.comment } +
            pendingRecurringCharges.map { it.comment }
    )
    val detectedRecurring = detectRecurringCharges(
        recordedSpends = recorded,
        recurringTemplates = recurringTemplates,
        today = today,
        merchantIndex = merchantIndex,
        categoryIndex = categoryIndex,
    )
    val detectedKeys = detectedRecurring.map { merchantIndex.canonicalKey(it.comment) }.toSet()
    val variable = recorded.filter {
        val date = it.date.toLocalDate()
        it.recurringTemplateId == null &&
            merchantIndex.canonicalKey(it.comment) !in detectedKeys &&
            date.isBefore(today)
    }

    val allInLookback = when (val months = lookback.months) {
        null -> variable
        else -> variable.filter { !it.date.toLocalDate().isBefore(today.minusMonths(months.toLong())) }
    }
    // Clamp to available data when the chosen window is narrower than the history.
    val historyRows = allInLookback.ifEmpty { variable }
    val historyDates = historyRows.map { it.date.toLocalDate() }
    val historyFrom = historyDates.minOrNull()
    val historyTo = if (historyFrom != null) today.minusDays(1) else null

    data class RecurringDayData(
        val categories: MutableMap<CategoryKey, BigDecimal> = linkedMapOf(),
        val purchases: MutableList<PredictionPurchase> = mutableListOf(),
    )

    val recurringByDate = mutableMapOf<LocalDate, RecurringDayData>()
    fun addRecurring(date: LocalDate, key: CategoryKey, amount: BigDecimal, name: String) {
        if (amount <= BigDecimal.ZERO) return
        val day = recurringByDate.getOrPut(date) { RecurringDayData() }
        day.categories[key] = (day.categories[key] ?: BigDecimal.ZERO) + amount
        val cleanName = name.trim()
        if (cleanName.isNotBlank()) {
            day.purchases += PredictionPurchase(
                name = cleanName,
                category = key,
                amount = amount.setScale(2, RoundingMode.HALF_UP),
                isRecurring = true,
            )
        }
    }

    val firstRecorded = recorded.minOfOrNull { it.date.toLocalDate() } ?: today
    val scheduledKeys = mutableSetOf<OccKey>()
    recurringTemplates
        .filter { it.isEffectivelyActive && it.amount > BigDecimal.ZERO }
        .forEach { template ->
            val cadence = template.cadenceSpec
            val anchor = template.phaseAnchor(firstRecorded)
            var date = template.resolvedNextPaymentDate(today)
            var guard = 0
            while (!date.isAfter(range.to) && guard < 400) {
                if (!date.isBefore(range.from)) {
                    scheduledKeys += OccKey(template.id, date)
                    val key = resolveCategoryKey(template.category, template.comment, categoryIndex)
                    addRecurring(
                        date = date,
                        key = key,
                        amount = template.amount.setScale(2, RoundingMode.HALF_UP),
                        name = template.comment,
                    )
                }
                val next = cadence.nextOccurrence(anchor, date)
                if (!next.isAfter(date)) break
                date = next
                guard++
            }
        }

    detectedRecurring.forEach { charge ->
        val cadence = charge.cadence.toCadence()
        val anchor = charge.nextExpectedDate
        var date = anchor
        var guard = 0
        while (!date.isAfter(range.to) && guard < 400) {
            if (!date.isBefore(range.from)) {
                addRecurring(date, charge.category, charge.amount, charge.comment)
            }
            val next = cadence.nextOccurrence(anchor, date)
            if (!next.isAfter(date)) break
            date = next
            guard++
        }
    }

    pendingRecurringCharges
        .filter {
            it.isUsableSpend() && it.recurringTemplateId != null &&
                !it.date.toLocalDate().isBefore(range.from) && !it.date.toLocalDate().isAfter(range.to)
        }
        .forEach { tx ->
            val date = tx.date.toLocalDate()
            val key = OccKey(tx.recurringTemplateId ?: 0, date)
            if (scheduledKeys.add(key)) {
                addRecurring(
                    date = date,
                    key = tx.categoryKey(categoryIndex),
                    amount = tx.value.setScale(2, RoundingMode.HALF_UP),
                    name = tx.comment,
                )
            }
        }

    if (historyRows.isEmpty() && recurringByDate.isEmpty()) return null

    val spendByDay = mutableMapOf<LocalDate, Double>()
    historyRows.forEach { tx ->
        val date = tx.date.toLocalDate()
        spendByDay[date] = (spendByDay[date] ?: 0.0) + tx.value.toDouble()
    }
    val anomalyAdjustment = computeAnomalyAdjustment(variable, spendByDay, today)
    val modeledSpendByDay = spendByDay.mapValues { (date, amount) ->
        anomalyAdjustment.adjustedByDay[date] ?: amount
    }
    val overallCategoryWeight = mutableMapOf<CategoryKey, Double>()
    val weekdayCategoryWeight = mutableMapOf<DayOfWeek, MutableMap<CategoryKey, Double>>()
    data class MerchantProfile(
        val key: String,
        val display: String,
        var weightedAmount: Double = 0.0,
        var weightedCount: Double = 0.0,
        val weekdayAmount: DoubleArray = DoubleArray(7),
        val weekdayCount: DoubleArray = DoubleArray(7),
        val categoryWeights: MutableMap<CategoryKey, Double> = linkedMapOf(),
    )
    val merchantProfiles = linkedMapOf<String, MerchantProfile>()
    historyRows.forEach { tx ->
        val date = tx.date.toLocalDate()
        val age = ChronoUnit.DAYS.between(date, today).coerceAtLeast(1)
        val weight = dayWeight(age)
        val value = tx.value.toDouble()
        val rawDay = spendByDay[date] ?: 0.0
        val adjustedDay = modeledSpendByDay[date] ?: rawDay
        val ratio = if (rawDay > 0.0) (adjustedDay / rawDay).coerceIn(0.0, 1.0) else 1.0
        val weightedValue = value * weight * ratio
        val key = tx.categoryKey(categoryIndex)
        overallCategoryWeight[key] = (overallCategoryWeight[key] ?: 0.0) + weightedValue
        val weekdayMap = weekdayCategoryWeight.getOrPut(date.dayOfWeek) { mutableMapOf() }
        weekdayMap[key] = (weekdayMap[key] ?: 0.0) + weightedValue

        val merchantKey = merchantIndex.canonicalKey(tx.comment)
        if (merchantKey.isNotBlank()) {
            val profile = merchantProfiles.getOrPut(merchantKey) {
                MerchantProfile(
                    key = merchantKey,
                    display = merchantIndex.display(tx.comment),
                )
            }
            profile.weightedAmount += weightedValue
            profile.weightedCount += weight
            val weekdayIndex = date.dayOfWeek.value - 1
            profile.weekdayAmount[weekdayIndex] += weightedValue
            profile.weekdayCount[weekdayIndex] += weight
            profile.categoryWeights[key] = (profile.categoryWeights[key] ?: 0.0) + weightedValue
        }
    }

    val (completedBudgetPeriods, overspentBudgetPeriods, budgetRisk) =
        computeBudgetRisk(budgetPeriods, recorded, today)

    val historyFromDate = historyFrom
    val historyDays = mutableListOf<HistoryDay>()
    var spanDays = 0
    if (historyFromDate != null) {
        var cursor: LocalDate = historyFromDate
        while (cursor.isBefore(today)) {
            val age = ChronoUnit.DAYS.between(cursor, today)
            historyDays += HistoryDay(
                date = cursor,
                amount = modeledSpendByDay[cursor] ?: 0.0,
                weight = dayWeight(age),
            )
            spanDays++
            cursor = cursor.plusDays(1)
        }
    }

    val totalWeight = historyDays.sumOf { it.weight }
    val weightedAmount = historyDays.sumOf { it.amount * it.weight }
    val weightedSpendDays = historyDays.sumOf { if (it.amount > 0.0) it.weight else 0.0 }
    val globalMean = if (totalWeight > 0.0) weightedAmount / totalWeight else 0.0
    val spendDayProbability = if (totalWeight > 0.0) weightedSpendDays / totalWeight else 0.0
    val conditionalSpendMean = if (weightedSpendDays > 0.0) weightedAmount / weightedSpendDays else 0.0
    val distinctSpendDays = historyDays.count { it.amount > 0.0 }

    val weekdayDayWeight = DoubleArray(7)
    val weekdaySpendWeight = DoubleArray(7)
    val weekdaySpendAmount = DoubleArray(7)
    val weekBuckets = mutableMapOf<Int, WeekBucket>()
    historyDays.forEach { day ->
        val index = day.date.dayOfWeek.value - 1
        weekdayDayWeight[index] += day.weight
        if (day.amount > 0.0) {
            weekdaySpendWeight[index] += day.weight
            weekdaySpendAmount[index] += day.amount * day.weight
        }
        val age = ChronoUnit.DAYS.between(day.date, today).toInt()
        val bucket = weekBuckets.getOrPut((age - 1) / 7) { WeekBucket() }
        bucket.weight += day.weight
        bucket.weightedAmount += day.amount * day.weight
        bucket.weightedAge += age * day.weight
    }

    val weekdayFactor = DoubleArray(7) { 1.0 }
    if (globalMean > 0.0 && totalWeight > 0.0) {
        for (index in 0 until 7) {
            val weekdayProbability = if (weekdayDayWeight[index] > 0.0) {
                (weekdaySpendWeight[index] + spendDayProbability * WEEKDAY_FREQUENCY_PRIOR) /
                    (weekdayDayWeight[index] + WEEKDAY_FREQUENCY_PRIOR)
            } else {
                spendDayProbability
            }
            val weekdayConditional = if (weekdaySpendWeight[index] + WEEKDAY_AMOUNT_PRIOR > 0.0) {
                (weekdaySpendAmount[index] + conditionalSpendMean * WEEKDAY_AMOUNT_PRIOR) /
                    (weekdaySpendWeight[index] + WEEKDAY_AMOUNT_PRIOR)
            } else {
                conditionalSpendMean
            }
            val weekdayMean = weekdayProbability * weekdayConditional
            weekdayFactor[index] = (weekdayMean / globalMean)
                .coerceIn(MIN_WEEKDAY_FACTOR, MAX_WEEKDAY_FACTOR)
        }
    }

    val dayOfMonthFactor = DoubleArray(32) { 1.0 }
    val dayOfMonthAdjusted = spanDays >= DAY_OF_MONTH_MIN_SPAN_DAYS &&
        distinctSpendDays >= DAY_OF_MONTH_MIN_SPEND_DAYS &&
        globalMean > 0.0
    if (dayOfMonthAdjusted) {
        val ratioWeight = DoubleArray(32)
        val domWeight = DoubleArray(32)
        historyDays.forEach { day ->
            val base = globalMean * weekdayFactor[day.date.dayOfWeek.value - 1]
            if (base > 0.0) {
                val ratio = (day.amount / base).coerceIn(0.0, 4.0)
                ratioWeight[day.date.dayOfMonth] += ratio * day.weight
                domWeight[day.date.dayOfMonth] += day.weight
            }
        }
        for (dom in 1..31) {
            if (domWeight[dom] > 0.0) {
                dayOfMonthFactor[dom] = (
                    (ratioWeight[dom] + DAY_OF_MONTH_PRIOR) /
                        (domWeight[dom] + DAY_OF_MONTH_PRIOR)
                    ).coerceIn(MIN_DAY_OF_MONTH_FACTOR, MAX_DAY_OF_MONTH_FACTOR)
            }
        }
    }

    val incomeSourceActive = if (activeTransactions.isNotEmpty()) activeTransactions else activeSpends
    val archivedForIncome = archivedWithoutActiveCopies(
        incomeSourceActive,
        archivedTransactions.map { it.toTransaction() },
    )
    val incomeRows = (incomeSourceActive + archivedForIncome).filter { tx ->
        tx.type == TransactionType.INCOME &&
            !tx.isDeleted &&
            !tx.isBudgetMarker &&
            tx.value > BigDecimal.ZERO &&
            tx.date.toLocalDate().isBefore(today)
    }
    val incomeDay = if (incomeRows.size >= INCOME_CYCLE_MIN_INCOME_ROWS) {
        val weights = DoubleArray(32)
        incomeRows.forEach { tx ->
            val date = tx.date.toLocalDate()
            val age = ChronoUnit.DAYS.between(date, today).coerceAtLeast(1)
            weights[date.dayOfMonth] += dayWeight(age)
        }
        (1..31).maxByOrNull { weights[it] }?.takeIf { weights[it] > 0.0 }
    } else {
        null
    }
    val incomeCycleAdjusted = incomeDay != null &&
        spanDays >= INCOME_CYCLE_MIN_DAYS &&
        globalMean > 0.0
    val incomeCycleFactor = DoubleArray(2) { 1.0 } // 0 = before payday, 1 = after payday
    if (incomeCycleAdjusted && incomeDay != null) {
        val ratioWeight = DoubleArray(2)
        val cycleWeight = DoubleArray(2)
        historyDays.forEach { day ->
            val base = globalMean *
                weekdayFactor[day.date.dayOfWeek.value - 1] *
                dayOfMonthFactor[day.date.dayOfMonth]
            if (base > 0.0) {
                val phase = if (day.date.isAfterPayday(incomeDay)) 1 else 0
                ratioWeight[phase] += (day.amount / base).coerceIn(0.0, 4.0) * day.weight
                cycleWeight[phase] += day.weight
            }
        }
        for (phase in 0..1) {
            if (cycleWeight[phase] > 0.0) {
                incomeCycleFactor[phase] = (
                    (ratioWeight[phase] + INCOME_CYCLE_PRIOR) /
                        (cycleWeight[phase] + INCOME_CYCLE_PRIOR)
                    ).coerceIn(INCOME_CYCLE_MIN_FACTOR, INCOME_CYCLE_MAX_FACTOR)
            }
        }
    }

    var trendSlopePerDay = 0.0
    if (spanDays >= TREND_MIN_SPAN_DAYS && weekBuckets.size >= TREND_MIN_WEEKS && globalMean > 0.0) {
        val points = weekBuckets.values.mapNotNull { bucket ->
            if (bucket.weight <= 0.0) return@mapNotNull null
            val x = -(bucket.weightedAge / bucket.weight)
            val y = bucket.weightedAmount / bucket.weight
            Triple(x, y, bucket.weight)
        }
        val pointWeight = points.sumOf { it.third }
        if (pointWeight > 0.0) {
            val meanX = points.sumOf { it.first * it.third } / pointWeight
            val meanY = points.sumOf { it.second * it.third } / pointWeight
            var covariance = 0.0
            var variance = 0.0
            points.forEach { (x, y, weight) ->
                val dx = x - meanX
                covariance += weight * dx * (y - meanY)
                variance += weight * dx * dx
            }
            if (variance > 1e-9) {
                trendSlopePerDay = covariance / variance
            }
        }
    }

    fun explanationForExpected(day: HistoryDay): Double {
        if (globalMean <= 0.0) return 0.0
        val phase = if (incomeCycleAdjusted && incomeDay != null && day.date.isAfterPayday(incomeDay)) 1 else 0
        return globalMean *
            weekdayFactor[day.date.dayOfWeek.value - 1] *
            dayOfMonthFactor[day.date.dayOfMonth] *
            incomeCycleFactor[phase]
    }

    var residualSquares = 0.0
    var residualMean = 0.0
    val residualValues = mutableListOf<WeightedValue>()
    historyDays.forEach { day ->
        val expected = explanationForExpected(day)
        val residual = day.amount - expected
        residualSquares += day.weight * residual * residual
        residualMean += day.weight * residual
        residualValues += WeightedValue(residual, day.weight)
    }
    val residualSigma = if (totalWeight > 0.0) {
        sqrt((residualSquares / totalWeight).coerceAtLeast(0.0))
    } else {
        0.0
    }
    val centeredResiduals = if (totalWeight > 0.0) {
        val meanResidual = residualMean / totalWeight
        residualValues.map { WeightedValue(it.value - meanResidual, it.weight) }
    } else {
        emptyList()
    }
    val lowResidualQuantile = weightedQuantile(centeredResiduals, RANGE_LOW_QUANTILE).coerceAtMost(0.0)
    val highResidualQuantile = weightedQuantile(centeredResiduals, RANGE_HIGH_QUANTILE).coerceAtLeast(0.0)

    val dayDates = mutableListOf<LocalDate>()
    var cursor = range.from
    while (!cursor.isAfter(range.to)) {
        dayDates += cursor
        cursor = cursor.plusDays(1)
    }

    fun variableExpectationFor(date: LocalDate): Double {
        if (globalMean <= 0.0) return 0.0
        val weekday = weekdayFactor[date.dayOfWeek.value - 1]
        val dom = dayOfMonthFactor[date.dayOfMonth]
        val phase = if (incomeCycleAdjusted && incomeDay != null && date.isAfterPayday(incomeDay)) 1 else 0
        val daysAhead = ChronoUnit.DAYS.between(today, date).coerceAtLeast(1)
        val trend = if (trendSlopePerDay != 0.0) {
            (1.0 + (trendSlopePerDay * daysAhead * TREND_DAMPING) / globalMean)
                .coerceIn(TREND_MIN_FACTOR, TREND_MAX_FACTOR)
        } else {
            1.0
        }
        return globalMean * weekday * dom * incomeCycleFactor[phase] * trend
    }

    val variableAmounts = allocateDailyCents(
        dayDates.map { date ->
            BigDecimal.valueOf(variableExpectationFor(date)).setScale(8, RoundingMode.HALF_UP)
        }
    )

    val categoryPriorRatio = if (totalWeight > 0.0) CATEGORY_PRIOR_DAYS / totalWeight else 1.0
    fun categoryWeightsFor(weekday: DayOfWeek): Map<CategoryKey, BigDecimal> {
        val weekdayMap = weekdayCategoryWeight[weekday].orEmpty()
        val keys = linkedSetOf<CategoryKey>()
        keys += overallCategoryWeight.keys
        keys += weekdayMap.keys
        return keys.associateWith { key ->
            val weekdayValue = weekdayMap[key] ?: 0.0
            val globalValue = (overallCategoryWeight[key] ?: 0.0) * categoryPriorRatio
            BigDecimal.valueOf(weekdayValue + globalValue).setScale(8, RoundingMode.HALF_UP)
        }
    }

    fun allocateNamedCents(total: BigDecimal, weights: Map<String, BigDecimal>): Map<String, BigDecimal> {
        if (total <= BigDecimal.ZERO) return emptyMap()
        val active = weights.filterValues { it > BigDecimal.ZERO }
        if (active.isEmpty()) return emptyMap()
        val totalCents = total.movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
        val weightTotal = active.values.fold(BigDecimal.ZERO) { acc, value -> acc + value }
        val raw = active.mapValues { (_, weight) ->
            weight.multiply(BigDecimal(totalCents)).divide(weightTotal, 6, RoundingMode.HALF_UP)
        }
        val floor = raw.mapValues { (_, value) -> value.setScale(0, RoundingMode.FLOOR).toLong() }
        var remainder = totalCents - floor.values.sum()
        val order = active.keys.sortedWith(
            compareByDescending<String> { raw.getValue(it) - BigDecimal(floor.getValue(it)) }
                .thenBy { it }
        )
        val cents = floor.toMutableMap()
        var index = 0
        while (remainder > 0 && order.isNotEmpty()) {
            val key = order[index % order.size]
            cents[key] = cents.getValue(key) + 1
            remainder--
            index++
        }
        return cents.mapValues { (_, value) -> BigDecimal(value).movePointLeft(2).setScale(2, RoundingMode.HALF_UP) }
    }

    val days = mutableListOf<PredictionDay>()
    dayDates.forEachIndexed { index, date ->
        val weekday = date.dayOfWeek
        val variableAmount = variableAmounts[index]
        val variableSplit = allocateCents(variableAmount, categoryWeightsFor(weekday))
        val recurringDay = recurringByDate[date] ?: RecurringDayData()
        val recurringCategories = recurringDay.categories
            .mapValues { (_, value) -> value.setScale(2, RoundingMode.HALF_UP) }
        val merged = linkedMapOf<CategoryKey, BigDecimal>()
        variableSplit.forEach { (key, value) -> merged[key] = (merged[key] ?: BigDecimal.ZERO) + value }
        recurringCategories.forEach { (key, value) -> merged[key] = (merged[key] ?: BigDecimal.ZERO) + value }
        val categories = merged
            .filterValues { it > BigDecimal.ZERO }
            .map { (key, value) -> PredictionCategoryAmount(key, value.setScale(2, RoundingMode.HALF_UP)) }
            .sortedWith(compareByDescending<PredictionCategoryAmount> { it.amount }.thenBy { it.key.sortKey() })
        val recurringAmount = recurringCategories.values.fold(BigDecimal.ZERO) { acc, value -> acc + value }
            .setScale(2, RoundingMode.HALF_UP)
        val total = variableAmount.add(recurringAmount).setScale(2, RoundingMode.HALF_UP)

        val variablePurchases = if (variableAmount > BigDecimal.ZERO && merchantProfiles.isNotEmpty()) {
            val weekdayIndex = weekday.value - 1
            val scored = merchantProfiles.values.mapNotNull { profile ->
                val weekdayScore = profile.weekdayAmount[weekdayIndex]
                val overallScore = profile.weightedAmount * 0.20
                val score = weekdayScore + overallScore
                if (score <= 0.0) return@mapNotNull null
                val category = profile.categoryWeights.maxByOrNull { it.value }?.key
                    ?: CategoryKey.BuiltIn(offlineClassify(profile.display))
                Triple(profile, score, category)
            }.sortedByDescending { it.second }
            val selected = scored.take(4)
            val weights = selected.associate { (profile, score, _) -> profile.key to BigDecimal.valueOf(score) }
            val allocated = allocateNamedCents(variableAmount, weights)
            selected.mapNotNull { (profile, _, category) ->
                val amount = allocated[profile.key] ?: return@mapNotNull null
                if (amount <= BigDecimal.ZERO) return@mapNotNull null
                PredictionPurchase(
                    name = profile.display,
                    category = category,
                    amount = amount,
                    isRecurring = false,
                )
            }.filter { it.amount > BigDecimal.ZERO }
        } else {
            emptyList()
        }

        val purchases = (variablePurchases + recurringDay.purchases)
            .sortedWith(
                compareByDescending<PredictionPurchase> { it.amount }
                    .thenBy { if (it.isRecurring) 1 else 0 }
                    .thenBy { it.name.lowercase() }
            )

        days += PredictionDay(
            date = date,
            amount = total,
            variable = variableAmount,
            recurring = recurringAmount,
            categories = categories,
            purchases = purchases,
        )
    }

    val totalsByCategory = linkedMapOf<CategoryKey, BigDecimal>()
    var variableTotal = BigDecimal.ZERO
    var recurringTotal = BigDecimal.ZERO
    var total = BigDecimal.ZERO
    days.forEach { day ->
        variableTotal += day.variable
        recurringTotal += day.recurring
        total += day.amount
        day.categories.forEach { item ->
            totalsByCategory[item.key] = (totalsByCategory[item.key] ?: BigDecimal.ZERO) + item.amount
        }
    }
    val categories = totalsByCategory
        .filterValues { it > BigDecimal.ZERO }
        .map { (key, value) -> PredictionCategoryAmount(key, value.setScale(2, RoundingMode.HALF_UP)) }
        .sortedWith(compareByDescending<PredictionCategoryAmount> { it.amount }.thenBy { it.key.sortKey() })
    val average = total.divide(BigDecimal(days.size.coerceAtLeast(1)), 2, RoundingMode.HALF_UP)

    val forecastDays = days.size.coerceAtLeast(1).toDouble()
    val rangeScale = sqrt(forecastDays)
    val variableTotalDouble = variableTotal.toDouble()
    val recurringTotalDouble = recurringTotal.toDouble()
    val budgetRiskSpread = when (budgetRisk) {
        PredictionBudgetRisk.AT_RISK -> BUDGET_RISK_SPREAD_AT_RISK
        PredictionBudgetRisk.WATCH -> BUDGET_RISK_SPREAD_WATCH
        else -> 1.0
    }
    val lowVariable = (variableTotalDouble + lowResidualQuantile * rangeScale * budgetRiskSpread)
        .coerceAtLeast(0.0)
    val highVariable = variableTotalDouble + highResidualQuantile * rangeScale * budgetRiskSpread
    val lowTotal = BigDecimal.valueOf(recurringTotalDouble + lowVariable)
        .setScale(2, RoundingMode.HALF_UP)
        .coerceAtMost(total)
    val highTotal = BigDecimal.valueOf(recurringTotalDouble + highVariable)
        .setScale(2, RoundingMode.HALF_UP)
        .coerceAtLeast(total)

    val confidence = when {
        historyDates.maxOrNull()?.isBefore(today.minusDays(30)) == true -> PredictionConfidence.LOW
        historyFrom != null &&
            spanDays >= 180 &&
            distinctSpendDays >= 25 &&
            totalWeight >= 60.0 &&
            residualSigma <= globalMean * 3.0 -> PredictionConfidence.HIGH
        historyFrom != null &&
            spanDays >= PREDICTION_MIN_HISTORY_DAYS &&
            distinctSpendDays >= 10 -> PredictionConfidence.MEDIUM
        else -> PredictionConfidence.LOW
    }

    val recentStart = maxOf(today.minusDays(30), historyFrom ?: today)
    var recentSpend = 0.0
    var recentDays = 0
    historyDays.forEach { day ->
        if (!day.date.isBefore(recentStart)) {
            recentSpend += spendByDay[day.date] ?: 0.0
            recentDays++
        }
    }
    val recentDailyAverage = if (recentDays > 0) {
        BigDecimal.valueOf(recentSpend / recentDays).setScale(2, RoundingMode.HALF_UP)
    } else {
        BigDecimal.ZERO.setScale(2)
    }
    val weekdayMinPercent = ((weekdayFactor.minOrNull() ?: 1.0) - 1.0).times(100).toInt()
    val weekdayMaxPercent = ((weekdayFactor.maxOrNull() ?: 1.0) - 1.0).times(100).toInt()
    val midpointDaysAhead = ChronoUnit.DAYS.between(today, range.from).coerceAtLeast(1) +
        days.size / 2.0
    val trendPercent = if (trendSlopePerDay != 0.0 && globalMean > 0.0) {
        ((trendSlopePerDay * midpointDaysAhead * TREND_DAMPING / globalMean).coerceIn(
            TREND_MIN_FACTOR - 1.0,
            TREND_MAX_FACTOR - 1.0,
        ) * 100.0).toInt()
    } else {
        0
    }

    return SpendingPrediction(
        range = range,
        lookback = lookback,
        period = period,
        days = days,
        categories = categories,
        total = total.setScale(2, RoundingMode.HALF_UP),
        variableTotal = variableTotal.setScale(2, RoundingMode.HALF_UP),
        recurringTotal = recurringTotal.setScale(2, RoundingMode.HALF_UP),
        averagePerDay = average,
        historyFrom = historyFrom,
        historyTo = historyTo,
        historySampleSize = historyRows.size,
        lowTotal = lowTotal,
        highTotal = highTotal,
        confidence = confidence,
        explanation = PredictionExplanation(
            recentDailyAverage = recentDailyAverage,
            weekdayMinPercent = weekdayMinPercent,
            weekdayMaxPercent = weekdayMaxPercent,
            trendPercent = trendPercent,
            dayOfMonthAdjusted = dayOfMonthAdjusted,
            incomeDay = incomeDay,
            incomeCycleAdjusted = incomeCycleAdjusted,
            anomaliesDownweighted = anomalyAdjustment.adjustedDays,
            completedBudgetPeriods = completedBudgetPeriods,
            overspentBudgetPeriods = overspentBudgetPeriods,
            budgetRisk = budgetRisk,
        ),
        detectedRecurring = detectedRecurring,
    )
}

/**
 * Rolling-origin backtest using only data available before each origin.
 * Returns MAE, WAPE, bias, and empirical range coverage for the variable forecast
 * (template-linked recurring rows are excluded so the comparison is like-for-like).
 */
fun runPredictionBacktest(
    activeSpends: List<Transaction>,
    archivedTransactions: List<ArchivedTransaction>,
    today: LocalDate,
    lookback: PredictionLookback = PredictionLookback.TWELVE,
    horizonDays: Int = 30,
    origins: Int = 4,
    stepDays: Int = 30,
    activeTransactions: List<Transaction> = emptyList(),
): PredictionBacktestResult {
    if (horizonDays <= 0 || origins <= 0 || stepDays <= 0) {
        return PredictionBacktestResult(
            samples = emptyList(),
            mae = BigDecimal.ZERO.setScale(2),
            wapePercent = null,
            bias = BigDecimal.ZERO.setScale(2),
            intervalCoveragePercent = 0,
        )
    }
    val allArchived = archivedWithoutActiveCopies(activeSpends, archivedTransactions.map { it.toTransaction() })
    val actualRows = (activeSpends + allArchived).filter {
        it.isUsableSpend() && it.recurringTemplateId == null && it.date.toLocalDate().isBefore(today)
    }
    val samples = mutableListOf<PredictionBacktestSample>()
    for (index in origins - 1 downTo 0) {
        val origin = today.minusDays(
            horizonDays.toLong() + index.toLong() * stepDays.toLong() + 1L
        )
        val historyActive = activeSpends.filter { it.date.toLocalDate().isBefore(origin) }
        val historyArchived = archivedTransactions.filter { it.date.toLocalDate().isBefore(origin) }
        val historyTransactions = activeTransactions.filter { it.date.toLocalDate().isBefore(origin) }
        val prediction = predictSpending(
            activeSpends = historyActive,
            archivedTransactions = historyArchived,
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = origin,
            period = PredictionPeriod.CUSTOM,
            lookback = lookback,
            customStart = origin.plusDays(1),
            customEnd = origin.plusDays(horizonDays.toLong()),
            activeTransactions = historyTransactions,
        ) ?: continue
        val actual = actualRows
            .filter { tx ->
                val date = tx.date.toLocalDate()
                !date.isBefore(prediction.range.from) && !date.isAfter(prediction.range.to)
            }
            .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
            .setScale(2, RoundingMode.HALF_UP)
        samples += PredictionBacktestSample(
            origin = origin,
            range = prediction.range,
            predicted = prediction.total,
            actual = actual,
            low = prediction.lowTotal,
            high = prediction.highTotal,
        )
    }
    if (samples.isEmpty()) {
        return PredictionBacktestResult(
            samples = emptyList(),
            mae = BigDecimal.ZERO.setScale(2),
            wapePercent = null,
            bias = BigDecimal.ZERO.setScale(2),
            intervalCoveragePercent = 0,
        )
    }
    val count = BigDecimal(samples.size)
    val sumAbs = samples.fold(BigDecimal.ZERO) { acc, sample ->
        acc + sample.predicted.subtract(sample.actual).abs()
    }
    val sumError = samples.fold(BigDecimal.ZERO) { acc, sample ->
        acc + sample.predicted.subtract(sample.actual)
    }
    val sumActual = samples.fold(BigDecimal.ZERO) { acc, sample -> acc + sample.actual }
    val mae = sumAbs.divide(count, 2, RoundingMode.HALF_UP)
    val bias = sumError.divide(count, 2, RoundingMode.HALF_UP)
    val wape = if (sumActual > BigDecimal.ZERO) {
        sumAbs.multiply(BigDecimal(100)).divide(sumActual, 2, RoundingMode.HALF_UP)
    } else {
        null
    }
    val covered = samples.count { sample ->
        sample.actual >= sample.low && sample.actual <= sample.high
    }
    return PredictionBacktestResult(
        samples = samples,
        mae = mae,
        wapePercent = wape,
        bias = bias,
        intervalCoveragePercent = covered * 100 / samples.size,
    )
}
