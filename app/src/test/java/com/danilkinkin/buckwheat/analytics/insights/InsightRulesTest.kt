package com.danilkinkin.buckwheat.analytics.insights

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Date

class InsightRulesTest {
    private val start = LocalDate.of(2026, 12, 1)
    private val end = LocalDate.of(2026, 12, 31)

    private fun inputs(
        today: LocalDate = LocalDate.of(2026, 12, 10),
        budget: String = "0",
        spent: String = "0",
        income: String = "0",
        categorySpent: Map<String, BigDecimal> = emptyMap(),
        baselineCycles: List<Map<String, BigDecimal>> = emptyList(),
        spendRows: List<InsightSpendRow> = emptyList(),
        upcomingBills: List<UpcomingBill> = emptyList(),
        subscriptionPriceChanges: List<SubscriptionPriceChange> = emptyList(),
        runway: RunwayInput? = null,
    ) = InsightInputs(
        today = today,
        periodStart = start,
        periodEnd = end,
        budget = BigDecimal(budget),
        spent = BigDecimal(spent),
        income = BigDecimal(income),
        categorySpent = categorySpent,
        baselineCycles = baselineCycles,
        spendRows = spendRows,
        upcomingBills = upcomingBills,
        subscriptionPriceChanges = subscriptionPriceChanges,
        runway = runway,
    )

    @Test
    fun budgetOverWhenSpentExceedsLimit() {
        val result = InsightRules.evaluate(inputs(budget = "1000", spent = "1200"))

        val fact = result.map { it.fact }.filterIsInstance<InsightFact.BudgetOver>().single()
        assertEquals(BigDecimal("1200"), fact.spent)
        assertEquals(BigDecimal("1000"), fact.limit)
        assertEquals(InsightSeverity.ALERT, result.first().severity)
    }

    @Test
    fun idCarriesVersionPeriodAndSeverity() {
        val result = InsightRules.evaluate(inputs(budget = "1000", spent = "1200"))

        val alert = result.first { it.severity == InsightSeverity.ALERT }
        assertTrue(alert.id, alert.id.startsWith("budget_over:v2:"))
        assertTrue(alert.id, alert.id.endsWith(":alert"))
    }

    @Test
    fun budgetPaceFlagsAfterQuarterWhenProjectedOver() {
        val result = InsightRules.evaluate(inputs(budget = "1000", spent = "400"))

        val fact = result.map { it.fact }.filterIsInstance<InsightFact.BudgetPace>().single()
        // Day 10 of 31: 400 * 31 / 10 projected.
        assertEquals(BigDecimal("1240"), fact.projected)
        // (1000 - 400) / 22 days left, rounded.
        assertEquals(BigDecimal("27"), fact.perDayLeft)
        assertEquals(22, fact.daysLeft)
    }

    @Test
    fun earlyHighSpendIsNotAPaceYet() {
        val result = InsightRules.evaluate(
            inputs(today = LocalDate.of(2026, 12, 3), budget = "1000", spent = "300"),
        )

        assertTrue(result.map { it.fact }.any { it is InsightFact.BudgetsOnTrack })
        assertTrue(result.map { it.fact }.none { it is InsightFact.BudgetPace })
    }

    @Test
    fun onTrackBudgetIsGood() {
        val result = InsightRules.evaluate(inputs(budget = "1000", spent = "100"))

        assertEquals(InsightSeverity.GOOD, result.single().severity)
        assertTrue(result.single().fact is InsightFact.BudgetsOnTrack)
    }

    @Test
    fun noBudgetNoBudgetInsight() {
        val result = InsightRules.evaluate(inputs(budget = "0", spent = "100"))

        assertTrue(result.none { it.fact is InsightFact.BudgetOver || it.fact is InsightFact.BudgetPace || it.fact is InsightFact.BudgetsOnTrack })
    }

    @Test
    fun categorySpikeNeedsTwoBaselineCycles() {
        val result = InsightRules.evaluate(
            inputs(
                categorySpent = mapOf("Food" to BigDecimal("500")),
                baselineCycles = listOf(mapOf("Food" to BigDecimal("100"))),
            ),
        )

        assertTrue(result.none { it.fact is InsightFact.CategorySpike })
    }

    @Test
    fun categorySpikeFlagsRise() {
        val result = InsightRules.evaluate(
            inputs(
                categorySpent = mapOf("Food" to BigDecimal("200")),
                baselineCycles = listOf(
                    mapOf("Food" to BigDecimal("100")),
                    mapOf("Food" to BigDecimal("100")),
                ),
            ),
        )

        val fact = result.map { it.fact }.filterIsInstance<InsightFact.CategorySpike>().single()
        assertEquals("Food", fact.category)
        assertEquals(BigDecimal("200"), fact.spent)
        assertEquals(BigDecimal("100.00"), fact.usual)
        assertEquals(100, fact.percentAbove)
    }

    @Test
    fun categorySpikeRespectsFloorForSmallCategories() {
        // Usual is 10 but the cycle total is 1000, so the 50-amount floor swallows the rise.
        val result = InsightRules.evaluate(
            inputs(
                categorySpent = mapOf("Food" to BigDecimal("16")),
                baselineCycles = listOf(
                    mapOf("Food" to BigDecimal("10"), "Rent" to BigDecimal("990")),
                    mapOf("Food" to BigDecimal("10"), "Rent" to BigDecimal("990")),
                ),
            ),
        )

        assertTrue(result.none { it.fact is InsightFact.CategorySpike })
    }

    @Test
    fun uncategorisedNeverSpikes() {
        val result = InsightRules.evaluate(
            inputs(
                categorySpent = mapOf("Others" to BigDecimal("500")),
                baselineCycles = listOf(
                    mapOf("Others" to BigDecimal("100")),
                    mapOf("Others" to BigDecimal("100")),
                ),
            ),
        )

        assertTrue(result.none { it.fact is InsightFact.CategorySpike })
    }

    @Test
    fun largeTransactionNeedsFiveSamples() {
        val result = InsightRules.evaluate(
            inputs(
                spendRows = listOf(
                    InsightSpendRow(BigDecimal("10"), "Food"),
                    InsightSpendRow(BigDecimal("10"), "Food"),
                    InsightSpendRow(BigDecimal("10"), "Food"),
                    InsightSpendRow(BigDecimal("100"), "Food"),
                ),
            ),
        )

        assertTrue(result.none { it.fact is InsightFact.LargeTransaction })
    }

    @Test
    fun largeTransactionFlagsOutlierAndIgnoresRecurring() {
        val result = InsightRules.evaluate(
            inputs(
                spendRows = listOf(
                    InsightSpendRow(BigDecimal("10"), "Food", "chai"),
                    InsightSpendRow(BigDecimal("10"), "Food", "chai"),
                    InsightSpendRow(BigDecimal("10"), "Food", "chai"),
                    InsightSpendRow(BigDecimal("10"), "Food", "chai"),
                    InsightSpendRow(BigDecimal("100"), "Food", "party"),
                    InsightSpendRow(BigDecimal("500"), "Food", "rent", isRecurring = true),
                ),
            ),
        )

        val fact = result.map { it.fact }.filterIsInstance<InsightFact.LargeTransaction>().single()
        assertEquals("party", fact.comment)
        assertEquals(10, fact.times)
    }

    @Test
    fun largeTransactionCapsAtThree() {
        val result = InsightRules.evaluate(
            inputs(
                spendRows = listOf(
                    InsightSpendRow(BigDecimal("10"), "Food"),
                    InsightSpendRow(BigDecimal("10"), "Food"),
                    InsightSpendRow(BigDecimal("10"), "Food"),
                    InsightSpendRow(BigDecimal("10"), "Food"),
                    InsightSpendRow(BigDecimal("10"), "Food"),
                    InsightSpendRow(BigDecimal("100"), "Food"),
                    InsightSpendRow(BigDecimal("200"), "Food"),
                    InsightSpendRow(BigDecimal("300"), "Food"),
                    InsightSpendRow(BigDecimal("400"), "Food"),
                ),
            ),
        )

        val amounts = result.map { it.fact }.filterIsInstance<InsightFact.LargeTransaction>().map { it.amount }
        assertEquals(
            listOf(BigDecimal("400"), BigDecimal("300"), BigDecimal("200")),
            amounts,
        )
    }

    @Test
    fun savingsRateGoodAtTwentyPercent() {
        val result = InsightRules.evaluate(inputs(income = "1000", spent = "700"))

        val fact = result.map { it.fact }.filterIsInstance<InsightFact.SavingsRate>().single()
        assertEquals(30, fact.percent)
        assertEquals(BigDecimal("300"), fact.saved)
        assertEquals(InsightSeverity.GOOD, result.first { it.fact is InsightFact.SavingsRate }.severity)
    }

    @Test
    fun savingsRateWarningWhenNegative() {
        val result = InsightRules.evaluate(inputs(income = "1000", spent = "1200"))

        val insight = result.first { it.fact is InsightFact.SavingsRate }
        assertEquals(InsightSeverity.WARNING, insight.severity)
        assertEquals(-20, (insight.fact as InsightFact.SavingsRate).percent)
    }

    @Test
    fun savingsRateHiddenWithoutIncomeOrBeforeAWeek() {
        assertTrue(InsightRules.evaluate(inputs(income = "0", spent = "100")).none { it.fact is InsightFact.SavingsRate })
        assertTrue(
            InsightRules.evaluate(inputs(today = LocalDate.of(2026, 12, 3), income = "1000", spent = "100"))
                .none { it.fact is InsightFact.SavingsRate },
        )
    }

    @Test
    fun runwayGoodAtThreeMonths() {
        val result = InsightRules.evaluate(
            inputs(runway = RunwayInput(balance = BigDecimal("3000"), monthlySpend = BigDecimal("1000"))),
        )

        val fact = result.map { it.fact }.filterIsInstance<InsightFact.MoneyLasts>().single()
        assertEquals(BigDecimal("3.00"), fact.months)
    }

    @Test
    fun runwayHiddenBelowTarget() {
        val result = InsightRules.evaluate(
            inputs(runway = RunwayInput(balance = BigDecimal("2500"), monthlySpend = BigDecimal("1000"))),
        )

        assertTrue(result.none { it.fact is InsightFact.MoneyLasts })
    }

    @Test
    fun idsAreStableAndCarryThePeriod() {
        val value = inputs(budget = "1000", spent = "1200")
        val first = InsightRules.evaluate(value).map { it.id }
        val second = InsightRules.evaluate(value).map { it.id }

        assertEquals(first, second)
        assertTrue(first.all { it.contains("2026-12-01") })
        assertEquals("2026-12-01", insightPeriodOf(first.first()))
    }

    @Test
    fun billsDueLineListsUpcomingBills() {
        val result = InsightRules.evaluate(
            inputs(
                upcomingBills = listOf(
                    UpcomingBill("Rent", BigDecimal("500"), LocalDate.of(2026, 12, 12)),
                    UpcomingBill("Net", BigDecimal("100"), LocalDate.of(2026, 12, 15)),
                ),
            ),
        )

        val fact = result.map { it.fact }.filterIsInstance<InsightFact.BillsDue>().single()
        assertEquals(2, fact.count)
        assertEquals(BigDecimal("600"), fact.total)
        assertEquals(listOf("Rent", "Net"), fact.names)
        assertEquals(LocalDate.of(2026, 12, 12), fact.firstDue)
    }

    @Test
    fun billsDueIgnoresPastDates() {
        val result = InsightRules.evaluate(
            inputs(
                upcomingBills = listOf(
                    UpcomingBill("old", BigDecimal("5"), LocalDate.of(2026, 12, 9)),
                ),
            ),
        )

        assertTrue(result.none { it.fact is InsightFact.BillsDue })
    }

    @Test
    fun thinDataGivesNoInsights() {
        assertTrue(InsightRules.evaluate(inputs()).isEmpty())
    }

    @Test
    fun runwayUsesAverageOfRecentArchivedPeriods() {
        val archived = listOf(
            archivedSpent(periodId = 1, value = "1000", daysAgo = 40),
            archivedSpent(periodId = 2, value = "2000", daysAgo = 10),
        )

        val runway = runwayInput(
            accountBalances = mapOf(1L to BigDecimal("3000"), 2L to BigDecimal("3000")),
            archived = archived,
            currentSpent = BigDecimal("500"),
            start = Date(),
            today = Date(),
        )

        assertEquals(BigDecimal("6000"), runway?.balance)
        assertEquals(BigDecimal("1500.00"), runway?.monthlySpend)
    }

    @Test
    fun runwayFallsBackToCurrentPaceWithoutArchive() {
        val start = Date(1_700_000_000_000L)
        val today = Date(start.time + 9L * 24 * 60 * 60 * 1000) // tenth day

        val runway = runwayInput(
            accountBalances = mapOf(1L to BigDecimal("3000")),
            archived = emptyList(),
            currentSpent = BigDecimal("500"),
            start = start,
            today = today,
        )

        // 500 over 10 days projected to 30.
        assertEquals(BigDecimal("1500.00"), runway?.monthlySpend)
    }

    @Test
    fun runwayNullWithoutBalanceOrSpend() {
        assertTrue(runwayInput(emptyMap(), emptyList(), BigDecimal("100"), Date(), Date()) == null)
        assertTrue(
            runwayInput(mapOf(1L to BigDecimal("100")), emptyList(), BigDecimal.ZERO, Date(), Date()) == null,
        )
    }

    @Test
    fun subscriptionPriceIncreaseWarns() {
        val insight = InsightRules.evaluate(
            inputs(
                subscriptionPriceChanges = listOf(
                    SubscriptionPriceChange("Netflix", BigDecimal("199"), BigDecimal("249")),
                ),
            ),
        ).first { it.fact is InsightFact.SubscriptionPriceChange }

        assertEquals(InsightSeverity.WARNING, insight.severity)
        assertTrue(insight.id.startsWith("subscription_price:v2:"))
    }

    @Test
    fun subscriptionPriceDecreaseIsGoodNews() {
        val insight = InsightRules.evaluate(
            inputs(
                subscriptionPriceChanges = listOf(
                    SubscriptionPriceChange("Spotify", BigDecimal("119"), BigDecimal("99")),
                ),
            ),
        ).first { it.fact is InsightFact.SubscriptionPriceChange }

        assertEquals(InsightSeverity.GOOD, insight.severity)
    }

    private fun archivedSpent(periodId: Int, value: String, daysAgo: Long): ArchivedTransaction =
        ArchivedTransaction(
            periodId = periodId,
            type = TransactionType.SPENT,
            value = BigDecimal(value),
            date = Date(System.currentTimeMillis() - daysAgo * 24 * 60 * 60 * 1000),
            comment = "",
        )
}
