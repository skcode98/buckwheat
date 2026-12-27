package com.danilkinkin.buckwheat.agent.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class IntentRouterTest {

    private val today = LocalDate.of(2026, 8, 10)

    @Test
    fun budgetLeftRoutesToBudgetStatus() {
        assertEquals(
            AgentIntent.BUDGET_STATUS,
            IntentRouter.route("How much budget is left?", today).intent,
        )
    }

    @Test
    fun categoryQuestionRoutesToBreakdownWithThisMonthSlot() {
        val routed = IntentRouter.route("Show spending by category this month", today)

        assertEquals(AgentIntent.CATEGORY_BREAKDOWN, routed.intent)
        assertEquals(LocalDate.of(2026, 8, 1), routed.from)
        assertEquals(today, routed.to)
    }

    @Test
    fun forecastQuestionRoutesToForecast() {
        assertEquals(
            AgentIntent.FORECAST,
            IntentRouter.route("Forecast my spending for the end of the month", today).intent,
        )
    }

    @Test
    fun compareQuestionRoutesToCompare() {
        assertEquals(
            AgentIntent.COMPARE_PERIODS,
            IntentRouter.route("Compare this period with the previous period", today).intent,
        )
    }

    @Test
    fun searchQuestionExtractsQuery() {
        val routed = IntentRouter.route("Search transactions for coffee", today)

        assertEquals(AgentIntent.TRANSACTION_SEARCH, routed.intent)
        assertEquals("coffee", routed.query)
    }

    @Test
    fun incomeQuestionRoutesToIncome() {
        assertEquals(
            AgentIntent.INCOME,
            IntentRouter.route("What was my income this month?", today).intent,
        )
    }

    @Test
    fun subscriptionQuestionRoutesToRecurring() {
        assertEquals(
            AgentIntent.RECURRING,
            IntentRouter.route("Do I have any recurring subscriptions?", today).intent,
        )
    }

    @Test
    fun trendQuestionRoutesToTrend() {
        assertEquals(
            AgentIntent.TREND,
            IntentRouter.route("Is my spending trend going up?", today).intent,
        )
    }

    @Test
    fun lastMonthSlotIsPreviousCalendarMonth() {
        val routed = IntentRouter.route("How much did I spend last month?", today)

        assertEquals(AgentIntent.SPEND_SUMMARY, routed.intent)
        assertEquals(LocalDate.of(2026, 7, 1), routed.from)
        assertEquals(LocalDate.of(2026, 7, 31), routed.to)
    }

    @Test
    fun lastSevenDaysSlotEndsToday() {
        val (from, to) = IntentRouter.dateSlots("spending last 7 days", today)

        assertEquals(today.minusDays(6), from)
        assertEquals(today, to)
    }

    @Test
    fun yesterdaySpendRoutesToSpendSummaryWithYesterdaySlot() {
        val routed = IntentRouter.route("yesterday spend", today)

        assertEquals(AgentIntent.SPEND_SUMMARY, routed.intent)
        assertEquals(today.minusDays(1), routed.from)
        assertEquals(today.minusDays(1), routed.to)
    }

    @Test
    fun unknownQuestionIsGeneralWithNoSlots() {
        val routed = IntentRouter.route("Hello there", today)

        assertEquals(AgentIntent.GENERAL, routed.intent)
        assertNull(routed.from)
        assertNull(routed.to)
    }

    @Test
    fun parseIntentKeyReadsOnlyExactKeys() {
        assertEquals(AgentIntent.FORECAST, IntentRouter.parseIntentKey("FORECAST"))
        assertEquals(AgentIntent.FORECAST, IntentRouter.parseIntentKey(" forecast. "))
        assertEquals(AgentIntent.TOP_MERCHANTS, IntentRouter.parseIntentKey("top_merchants"))
    }

    @Test
    fun howMuchWithTypoSpendVerbOnMerchantRoutesToSearch() {
        val routed = IntentRouter.route("How much spenf on panipuri?", today)

        assertEquals(AgentIntent.TRANSACTION_SEARCH, routed.intent)
        assertEquals("panipuri", routed.query)
    }

    @Test
    fun merchantSearchKeepsExplicitDateSlot() {
        val routed = IntentRouter.route("How much did I spend on panipuri yesterday?", today)

        assertEquals(AgentIntent.TRANSACTION_SEARCH, routed.intent)
        assertEquals("panipuri", routed.query)
        assertEquals(today.minusDays(1), routed.from)
        assertEquals(today.minusDays(1), routed.to)
    }

    @Test
    fun howMuchSpentOnCategoryStillRoutesToBreakdown() {
        val routed = IntentRouter.route("How much did I spend on food?", today)

        assertEquals(AgentIntent.CATEGORY_BREAKDOWN, routed.intent)
    }

    @Test
    fun parseIntentKeyRejectsGeneralAndGarbage() {
        assertNull(IntentRouter.parseIntentKey("GENERAL"))
        assertNull(IntentRouter.parseIntentKey("Icannot tell"))
        assertNull(IntentRouter.parseIntentKey(""))
        // Prose, negations and write-intents are never trusted from the classifier.
        assertNull(IntentRouter.parseIntentKey("The intent is INCOME."))
        assertNull(IntentRouter.parseIntentKey("not BUDGET_STATUS, it is SPEND_SUMMARY"))
        assertNull(IntentRouter.parseIntentKey("ADD_TRANSACTION"))
        assertNull(IntentRouter.parseIntentKey("DELETE_LAST"))
    }
}
