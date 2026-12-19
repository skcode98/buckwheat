package com.danilkinkin.buckwheat.analytics.insights

import java.math.BigDecimal
import java.time.LocalDate

/** One SPENT row of the current period, as the rules see it. */
data class InsightSpendRow(
    val amount: BigDecimal,
    val category: String?,
    val comment: String = "",
    val isRecurring: Boolean = false,
)

/** What the runway rule needs: money held and what a usual month costs. */
data class RunwayInput(
    val balance: BigDecimal,
    val monthlySpend: BigDecimal,
)

/** A recurring bill coming up: what it is, how much, and when. */
data class UpcomingBill(
    val name: String,
    val amount: BigDecimal,
    val dueDate: LocalDate,
)

/** A recurring charge whose latest recorded amount no longer matches its template. */
data class SubscriptionPriceChange(
    val name: String,
    val expected: BigDecimal,
    val actual: BigDecimal,
)

/**
 * Everything the rules read. [categorySpent] and [baselineCycles] hold SPENT totals only;
 * [baselineCycles] is oldest first, one map per earlier period that had any activity.
 */
data class InsightInputs(
    val today: LocalDate,
    val periodStart: LocalDate,
    val periodEnd: LocalDate,
    val budget: BigDecimal = BigDecimal.ZERO,
    val spent: BigDecimal = BigDecimal.ZERO,
    val income: BigDecimal = BigDecimal.ZERO,
    val categorySpent: Map<String, BigDecimal> = emptyMap(),
    val baselineCycles: List<Map<String, BigDecimal>> = emptyList(),
    val spendRows: List<InsightSpendRow> = emptyList(),
    val upcomingBills: List<UpcomingBill> = emptyList(),
    val subscriptionPriceChanges: List<SubscriptionPriceChange> = emptyList(),
    val runway: RunwayInput? = null,
)
