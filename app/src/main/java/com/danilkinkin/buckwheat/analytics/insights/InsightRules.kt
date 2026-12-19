package com.danilkinkin.buckwheat.analytics.insights

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.temporal.ChronoUnit

/**
 * Pure rules from [InsightInputs] to what needs attention this period. Each rule hides
 * itself when the data is too thin to say anything, so an empty result is a valid answer.
 */
object InsightRules {

    /** Most severe first; within a severity, in the order of the rules below. */
    fun evaluate(inputs: InsightInputs): List<Insight> {
        val period = inputs.periodStart.toString()
        return (
            budgets(inputs, period) +
                billsDue(inputs, period) +
                subscriptionPriceChanges(inputs, period) +
                categorySpikes(inputs, period) +
                largeTransactions(inputs, period) +
                savingsRate(inputs, period) +
                runway(inputs, period)
            )
            // Severity is part of the key: dismissing a warning must not hide a later alert.
            .map { it.copy(id = "${it.id}:${it.severity.name.lowercase()}") }
            .sortedBy { it.severity }
    }

    /**
     * Over the limit (or at it with days to go), or on pace to pass it once a quarter of
     * the window has gone (day-one rent isn't a trend). A budget that is fine gets one
     * "on track" line.
     */
    internal fun budgets(inputs: InsightInputs, period: String): List<Insight> {
        if (inputs.budget.signum() <= 0) return emptyList()
        val windowDays = ChronoUnit.DAYS.between(inputs.periodStart, inputs.periodEnd).toInt() + 1
        val daysElapsed = (ChronoUnit.DAYS.between(inputs.periodStart, inputs.today).toInt() + 1)
            .coerceIn(1, windowDays)
        val daysLeft = windowDays - daysElapsed + 1
        val projected = inputs.spent.multiply(BigDecimal(windowDays))
            .divide(BigDecimal(daysElapsed), 0, RoundingMode.HALF_UP)
        val over = inputs.spent > inputs.budget
        val paceFlagged = daysElapsed * 4 >= windowDays && projected > inputs.budget
        if (!over && !paceFlagged) {
            return listOf(
                Insight(
                    id("budgets_on_track", period, "all"),
                    InsightSeverity.GOOD,
                    InsightFact.BudgetsOnTrack(1),
                ),
            )
        }
        // Nothing left a day with days to go reads as used up, not as "0 a day".
        val perDayLeft = (inputs.budget - inputs.spent)
            .divide(BigDecimal(daysLeft), 0, RoundingMode.HALF_UP)
        return if (over || perDayLeft.signum() <= 0) {
            listOf(
                Insight(
                    id("budget_over", period, "all"),
                    InsightSeverity.ALERT,
                    InsightFact.BudgetOver(inputs.spent, inputs.budget),
                ),
            )
        } else {
            listOf(
                Insight(
                    id("budget_pace", period, "all"),
                    InsightSeverity.WARNING,
                    InsightFact.BudgetPace(inputs.spent, inputs.budget, projected, perDayLeft, daysLeft),
                ),
            )
        }
    }

    /**
     * Recurring bills due within [BILLS_DAYS] days, one line for all of them: the id names
     * the bills and their dates, so a dismissal lasts only while the same bills are due.
     */
    internal fun billsDue(inputs: InsightInputs, period: String): List<Insight> {
        val due = inputs.upcomingBills
            .filter { !it.dueDate.isBefore(inputs.today) }
            .sortedBy { it.dueDate }
        if (due.isEmpty()) return emptyList()
        val total = due.fold(BigDecimal.ZERO) { acc, bill -> acc + bill.amount }
        val key = due.joinToString(",") { "${it.dueDate}@${it.amount.toPlainString()}" }
        return listOf(
            Insight(
                id("bills_due", period, key),
                InsightSeverity.WARNING,
                InsightFact.BillsDue(due.size, total, due.first().dueDate, BILLS_DAYS, due.map { it.name }),
            ),
        )
    }

    /**
     * A recurring charge whose latest amount differs from its template: a subscription
     * that got more expensive warns, one that got cheaper is good news.
     */
    internal fun subscriptionPriceChanges(inputs: InsightInputs, period: String): List<Insight> =
        inputs.subscriptionPriceChanges.map { change ->
            Insight(
                id("subscription_price", period, change.name),
                if (change.actual > change.expected) InsightSeverity.WARNING else InsightSeverity.GOOD,
                InsightFact.SubscriptionPriceChange(change.name, change.expected, change.actual),
            )
        }

    /**
     * A category already [SPIKE_RATIO] times its usual this period, against the average of
     * up to [BASELINE_CYCLES] earlier periods that had activity. Needs [MIN_BASELINE] of
     * them, and a rise worth at least [SPIKE_FLOOR] of an average period's spending, so a
     * coffee going from 3 to 9 isn't news. Uncategorised spending is never flagged.
     */
    internal fun categorySpikes(inputs: InsightInputs, period: String): List<Insight> {
        val baseline = inputs.baselineCycles.takeLast(BASELINE_CYCLES)
        if (baseline.size < MIN_BASELINE) return emptyList()
        val count = BigDecimal(baseline.size)
        val avgCycleTotal = baseline
            .fold(BigDecimal.ZERO) { sum, cycle -> sum + cycle.values.fold(BigDecimal.ZERO) { a, v -> a + v } }
            .divide(count, 2, RoundingMode.HALF_UP)
        val floor = avgCycleTotal.multiply(SPIKE_FLOOR)
        return inputs.categorySpent.entries
            .filter { (category, _) -> category.isNotBlank() && !category.equals(UNCATEGORISED, ignoreCase = true) }
            .mapNotNull { (category, spent) ->
                val usual = baseline
                    .fold(BigDecimal.ZERO) { sum, cycle -> sum + (cycle[category] ?: BigDecimal.ZERO) }
                    .divide(count, 2, RoundingMode.HALF_UP)
                if (usual.signum() <= 0 || spent < usual.multiply(SPIKE_RATIO) || spent - usual < floor) {
                    return@mapNotNull null
                }
                val percent = (spent - usual).multiply(HUNDRED).divide(usual, 0, RoundingMode.HALF_UP).toInt()
                Insight(
                    id("category_spike", period, category),
                    InsightSeverity.WARNING,
                    InsightFact.CategorySpike(category, spent, usual, percent),
                )
            }
            .sortedByDescending { (it.fact as InsightFact.CategorySpike).let { f -> f.spent - f.usual } }
            .take(MAX_PER_RULE)
    }

    /**
     * A spend over [LARGE_TIMES] times its category's median, once the category has
     * [MIN_SAMPLES] rows. Recurring rows are expected, so none counts.
     */
    internal fun largeTransactions(inputs: InsightInputs, period: String): List<Insight> =
        inputs.spendRows
            .filter { !it.isRecurring && it.amount.signum() > 0 }
            .groupBy { it.category?.takeIf { c -> c.isNotBlank() } ?: UNCATEGORISED }
            .flatMap { (category, group) ->
                if (group.size < MIN_SAMPLES) return@flatMap emptyList()
                val median = median(group.map { it.amount })
                if (median.signum() <= 0) return@flatMap emptyList()
                group.filter { it.amount > median.multiply(BigDecimal(LARGE_TIMES)) }
                    .map { row ->
                        Insight(
                            id("large_spend", period, "$category:${row.comment}:${row.amount.toPlainString()}"),
                            InsightSeverity.WARNING,
                            InsightFact.LargeTransaction(
                                comment = row.comment,
                                category = row.category,
                                amount = row.amount,
                                usual = median,
                                times = row.amount.divide(median, 0, RoundingMode.DOWN).toInt(),
                            ),
                        )
                    }
            }
            .sortedByDescending { (it.fact as InsightFact.LargeTransaction).amount }
            .take(MAX_PER_RULE)

    /**
     * The share of income kept, once a week of the period has gone and only with income
     * recorded. Worth saying when it is [GOOD_SAVINGS_PERCENT] or more, or below zero.
     */
    internal fun savingsRate(inputs: InsightInputs, period: String): List<Insight> {
        val days = ChronoUnit.DAYS.between(inputs.periodStart, inputs.today) + 1
        if (days < MIN_SAVINGS_DAYS) return emptyList()
        if (inputs.income.signum() <= 0) return emptyList()
        val saved = inputs.income - inputs.spent
        val exact = saved.multiply(HUNDRED).divide(inputs.income, 0, RoundingMode.HALF_UP)
        val severity = when {
            exact >= BigDecimal(GOOD_SAVINGS_PERCENT) -> InsightSeverity.GOOD
            exact.signum() < 0 -> InsightSeverity.WARNING
            else -> return emptyList()
        }
        // Floored before narrowing, so a huge deficit can't wrap round into a gain.
        val percent = exact.max(BigDecimal(-MAX_SHOWN_PERCENT)).toInt()
        return listOf(
            Insight(
                id("savings_rate", period, severity.name),
                severity,
                InsightFact.SavingsRate(inputs.income, saved, percent),
            ),
        )
    }

    /** How long the money held would last at a usual month's spending, as good news from [TARGET_RUNWAY_MONTHS]. */
    internal fun runway(inputs: InsightInputs, period: String): List<Insight> {
        val data = inputs.runway ?: return emptyList()
        if (data.balance.signum() <= 0 || data.monthlySpend.signum() <= 0) return emptyList()
        val months = data.balance.divide(data.monthlySpend, 2, RoundingMode.HALF_UP)
        if (months < BigDecimal(TARGET_RUNWAY_MONTHS)) return emptyList()
        return listOf(
            Insight(
                id("runway", period, "held"),
                InsightSeverity.GOOD,
                InsightFact.MoneyLasts(months, data.balance, data.monthlySpend),
            ),
        )
    }

    private fun id(rule: String, period: String, subject: String) = "$rule:v2:$period:$subject"

    private fun median(values: List<BigDecimal>): BigDecimal {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]).divide(BigDecimal(2), 2, RoundingMode.HALF_UP)
        }
    }

    private const val UNCATEGORISED = "Others"
    private val HUNDRED = BigDecimal(100)
    private val SPIKE_RATIO = BigDecimal("1.5")
    private val SPIKE_FLOOR = BigDecimal("0.05")
    private const val BASELINE_CYCLES = 3
    private const val MIN_BASELINE = 2
    private const val MIN_SAMPLES = 5
    private const val MAX_SHOWN_PERCENT = 999
    private const val LARGE_TIMES = 3
    private const val MAX_PER_RULE = 3
    private const val GOOD_SAVINGS_PERCENT = 20
    private const val MIN_SAVINGS_DAYS = 7
    private const val TARGET_RUNWAY_MONTHS = 3
    private const val BILLS_DAYS = 7
}
