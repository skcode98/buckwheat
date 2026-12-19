package com.danilkinkin.buckwheat.analytics.insights

import java.math.BigDecimal
import java.time.LocalDate

/** Declared in display order: what needs attention first. */
enum class InsightSeverity { ALERT, WARNING, GOOD }

/**
 * What a rule found, with its evidence as values, never as text: the screen words and
 * formats it, so amounts follow the privacy toggle and the user's locale.
 */
sealed interface InsightFact {
    data class BudgetOver(
        val spent: BigDecimal,
        val limit: BigDecimal,
    ) : InsightFact

    /** On pace to pass [limit] by the period's end: [perDayLeft] a day keeps it inside. */
    data class BudgetPace(
        val spent: BigDecimal,
        val limit: BigDecimal,
        val projected: BigDecimal,
        val perDayLeft: BigDecimal,
        val daysLeft: Int,
    ) : InsightFact

    data class BudgetsOnTrack(val count: Int) : InsightFact

    /** [count] bills ([names]) due within [withinDays] days, [total] together, first on [firstDue]. */
    data class BillsDue(
        val count: Int,
        val total: BigDecimal,
        val firstDue: LocalDate,
        val withinDays: Int,
        val names: List<String>,
    ) : InsightFact

    /** A repeating charge now costs [actual] instead of the [expected] template amount. */
    data class SubscriptionPriceChange(
        val name: String,
        val expected: BigDecimal,
        val actual: BigDecimal,
    ) : InsightFact

    /** [spent] so far this period against the [usual] of the periods before it. */
    data class CategorySpike(
        val category: String,
        val spent: BigDecimal,
        val usual: BigDecimal,
        val percentAbove: Int,
    ) : InsightFact

    /** [amount] is [times] the [usual] (median) spend in [category]. */
    data class LargeTransaction(
        val comment: String,
        val category: String?,
        val amount: BigDecimal,
        val usual: BigDecimal,
        val times: Int,
    ) : InsightFact

    /** [percent] of [income] kept this period; negative when more went out than came in. */
    data class SavingsRate(
        val income: BigDecimal,
        val saved: BigDecimal,
        val percent: Int,
    ) : InsightFact

    /** What's held ([balance]) would last [months] at [monthlySpend] a usual month. */
    data class MoneyLasts(
        val months: BigDecimal,
        val balance: BigDecimal,
        val monthlySpend: BigDecimal,
    ) : InsightFact
}

/**
 * One finding. [id] is stable for the period (`rule:v1:<periodStart>:<subject>`),
 * which is what a dismissal remembers.
 */
data class Insight(
    val id: String,
    val severity: InsightSeverity,
    val fact: InsightFact,
)

/** The period an [Insight.id] belongs to (its third part), or null for another form. */
fun insightPeriodOf(id: String): String? = id.split(':').getOrNull(2)
