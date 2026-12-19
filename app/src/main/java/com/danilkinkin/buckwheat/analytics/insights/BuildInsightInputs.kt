package com.danilkinkin.buckwheat.analytics.insights

import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Date

private const val OTHERS = "Others"
private val ONE_CENT = BigDecimal("0.01")

private fun Date.toLocalDate(): LocalDate = toInstant().atZone(ZoneId.systemDefault()).toLocalDate()

/** Assembles the rules' inputs from the period data the analytics screens already hold. */
fun buildInsightInputs(
    today: Date,
    start: Date?,
    end: Date?,
    budget: BigDecimal,
    spends: List<Transaction>,
    archived: List<ArchivedTransaction>,
    upcomingBills: List<UpcomingBill> = emptyList(),
    subscriptionPriceChanges: List<SubscriptionPriceChange> = emptyList(),
    runway: RunwayInput? = null,
): InsightInputs? {
    if (start == null || end == null) return null
    val spentRows = spends.filter { it.type == TransactionType.SPENT && !it.isBudgetMarker }
    val spent = spentRows.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
    val income = spends
        .filter { it.type == TransactionType.INCOME && !it.isBudgetMarker }
        .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
    val categorySpent = spentRows
        .groupBy { it.category.orEmpty().ifBlank { OTHERS } }
        .mapValues { (_, rows) -> rows.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value } }
    // One map per archived period with activity, oldest first by its last transaction.
    val baselineCycles = archived
        .filter { it.type == TransactionType.SPENT && !it.isBudgetMarker }
        .groupBy { it.periodId }
        .toList()
        .sortedBy { (_, rows) -> rows.maxOf { it.date } }
        .map { (_, rows) ->
            rows.groupBy { it.category.orEmpty().ifBlank { OTHERS } }
                .mapValues { (_, group) -> group.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value } }
        }
        .filter { it.isNotEmpty() }
    return InsightInputs(
        today = today.toLocalDate(),
        periodStart = start.toLocalDate(),
        periodEnd = end.toLocalDate(),
        budget = budget,
        spent = spent,
        income = income,
        categorySpent = categorySpent,
        baselineCycles = baselineCycles,
        spendRows = spentRows.map {
            InsightSpendRow(amount = it.value, category = it.category, comment = it.comment)
        },
        upcomingBills = upcomingBills,
        subscriptionPriceChanges = subscriptionPriceChanges,
        runway = runway,
    )
}

/**
 * What the runway rule needs from the money on hand: the summed account balances and a
 * usual month of spending - the average of the recent archived periods when they exist,
 * otherwise the pace of the current period projected to 30 days. Null when unknown.
 */
fun runwayInput(
    accountBalances: Map<Long, BigDecimal>,
    archived: List<ArchivedTransaction>,
    currentSpent: BigDecimal,
    start: Date,
    today: Date,
): RunwayInput? {
    val balance = accountBalances.values.fold(BigDecimal.ZERO) { acc, v -> acc + v }
    if (balance.signum() <= 0) return null
    val perPeriod = archived
        .filter { it.type == TransactionType.SPENT && !it.isBudgetMarker }
        .groupBy { it.periodId }
        .toList()
        .sortedByDescending { (_, rows) -> rows.maxOf { it.date } }
        .take(3)
        .map { (_, rows) -> rows.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value } }
    val monthlySpend = if (perPeriod.isNotEmpty()) {
        perPeriod.reduce(BigDecimal::add)
            .divide(BigDecimal(perPeriod.size), 2, RoundingMode.HALF_UP)
    } else {
        // Inclusive day count, matching the budgets rule (the start day itself is day one).
        val elapsed = (ChronoUnit.DAYS.between(start.toLocalDate(), today.toLocalDate()) + 1)
            .toInt().coerceAtLeast(1)
        currentSpent.multiply(BigDecimal(30)).divide(BigDecimal(elapsed), 2, RoundingMode.HALF_UP)
    }
    if (monthlySpend.signum() <= 0) return null
    return RunwayInput(balance, monthlySpend)
}

/** Enabled recurring templates due within [withinDays] days from [today], soonest first. */
fun upcomingBills(
    templates: List<RecurringTemplate>,
    today: LocalDate,
    withinDays: Int = 7,
): List<UpcomingBill> =
    templates
        .filter { it.enabled && it.amount.signum() > 0 }
        .mapNotNull { template ->
            val due = nextDueDate(template.dayOfMonth, today)
            if (ChronoUnit.DAYS.between(today, due) > withinDays) {
                null
            } else {
                UpcomingBill(template.comment, template.amount, due)
            }
        }
        .sortedBy { it.dueDate }

// The next occurrence of a monthly day, clamped to the month's length (a 31st bill
// falls on the 30th in a 30-day month).
private fun nextDueDate(dayOfMonth: Int, today: LocalDate): LocalDate {
    val day = dayOfMonth.coerceAtLeast(1)
    fun inMonth(month: LocalDate): LocalDate =
        month.withDayOfMonth(day.coerceAtMost(month.lengthOfMonth()))
    val thisMonth = inMonth(today)
    return if (!thisMonth.isBefore(today)) thisMonth else inMonth(today.plusMonths(1))
}

/**
 * Enabled templates whose latest recorded charge no longer matches the template amount.
 * A recurring payment creates a transaction carrying the template's comment, so the
 * newest SPENT row with that comment is the price actually charged.
 */
fun subscriptionPriceChanges(
    spends: List<Transaction>,
    templates: List<RecurringTemplate>,
): List<SubscriptionPriceChange> =
    templates
        .filter { it.enabled && it.comment.isNotBlank() }
        .mapNotNull { template ->
            val latest = spends
                .filter {
                    it.type == TransactionType.SPENT &&
                        !it.isBudgetMarker &&
                        it.comment == template.comment
                }
                .maxByOrNull { it.date }
                ?: return@mapNotNull null
            if (latest.value.subtract(template.amount).abs() > ONE_CENT) {
                SubscriptionPriceChange(template.comment, template.amount, latest.value)
            } else {
                null
            }
        }
