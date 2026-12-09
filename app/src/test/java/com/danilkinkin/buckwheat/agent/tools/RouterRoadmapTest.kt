package com.danilkinkin.buckwheat.agent.tools

import com.danilkinkin.buckwheat.data.categories.SpendCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class RouterRoadmapTest {

    @Test
    fun addThousandsAmountIsNotDividedBy100() {
        // "1,500" is fifteen hundred, not 1.5 — the old replace(',', '.') bug.
        val draft = IntentRouter.parseAddTransaction("add 1,500 groceries")
        assertNotNull(draft)
        assertEquals(0, BigDecimal("1500").compareTo(draft!!.amount))
        assertEquals(0, BigDecimal("12.50").compareTo(IntentRouter.parseMoneyAmount("12,50")!!))
        assertEquals(
            0,
            BigDecimal("1234.56").compareTo(IntentRouter.parseMoneyAmount("1,234.56")!!),
        )
    }

    @Test
    fun addExpenseParsesAmountCategoryAndIncomeFlag() {
        val draft = IntentRouter.parseAddTransaction("add 250 groceries yesterday")
        assertNotNull(draft)
        assertEquals(0, BigDecimal("250").compareTo(draft!!.amount))
        assertEquals(SpendCategory.FOOD, draft.category)
        assertFalse(draft.isIncome)
        assertTrue(draft.comment.contains("groceries"))
    }

    @Test
    fun addIncomeParsesAsIncome() {
        val draft = IntentRouter.parseAddTransaction("add income 5000 salary")
        assertNotNull(draft)
        assertTrue(draft!!.isIncome)
        assertEquals(0, BigDecimal("5000").compareTo(draft.amount))
    }

    @Test
    fun addWithoutAmountIsNotADraft() {
        assertNull(IntentRouter.parseAddTransaction("add groceries"))
        assertNull(IntentRouter.parseAddTransaction("show my spending"))
    }

    @Test
    fun routeDetectsAddTransactionBeforeGeneral() {
        val routed = IntentRouter.route("add 250 groceries yesterday")
        assertEquals(AgentIntent.ADD_TRANSACTION, routed.intent)
        assertNotNull(routed.amount)
    }

    @Test
    fun routeDetectsWhatIfWithPercentAndCategory() {
        val routed = IntentRouter.route("what if I cut food spending by 10%")
        assertEquals(AgentIntent.WHAT_IF, routed.intent)
        assertEquals(10.0, routed.percent!!, 0.001)
        assertEquals(SpendCategory.FOOD, routed.category)
    }

    @Test
    fun routeDetectsDeleteLast() {
        val routed = IntentRouter.route("delete last spend")
        assertEquals(AgentIntent.DELETE_LAST, routed.intent)
        assertTrue(IntentRouter.isDeleteLastRequest("remove the last transaction"))
        assertFalse(IntentRouter.isDeleteLastRequest("delete groceries from list"))
    }

    @Test
    fun routeDetectsCategoryDelta() {
        val routed = IntentRouter.route("why is my food spending higher this month")
        assertEquals(AgentIntent.CATEGORY_DELTA, routed.intent)
        assertEquals(SpendCategory.FOOD, routed.category)
    }

    @Test
    fun routeDetectsBiggestExpense() {
        val routed = IntentRouter.route("what was my biggest expense this month")
        assertEquals(AgentIntent.BIGGEST_EXPENSE, routed.intent)
    }

    @Test
    fun routeDetectsMerchantSpendQuery() {
        val routed = IntentRouter.route("how much did I spend at Amazon?")
        assertEquals(AgentIntent.TRANSACTION_SEARCH, routed.intent)
        assertEquals("Amazon", routed.query)

        val coffee = IntentRouter.route("how much have I spent on coffee shops this month")
        assertEquals(AgentIntent.TRANSACTION_SEARCH, coffee.intent)
        assertEquals("coffee shops", coffee.query)
    }

    @Test
    fun routeDetectsWhereDidMyMoneyGo() {
        val routed = IntentRouter.route("where did my money go this month")
        assertEquals(AgentIntent.CATEGORY_BREAKDOWN, routed.intent)
    }

    @Test
    fun plainTotalQuestionStaysSpendSummary() {
        // Merchant extraction must not swallow ordinary totals ("spent on it" etc.).
        val routed = IntentRouter.route("how much did I spend on it")
        assertEquals(AgentIntent.SPEND_SUMMARY, routed.intent)
    }

    @Test
    fun categoryTrapsDoNotSubstringMatch() {
        // "currently" contains "rent", "label" contains "lab", "team" contains "tea":
        // word-boundary matching must not assign BILLS/HEALTH/FOOD to these.
        val currently = IntentRouter.route("how much have i spent currently this month")
        assertEquals(AgentIntent.SPEND_SUMMARY, currently.intent)
        assertEquals(null, currently.category)

        val label = IntentRouter.route("show label transactions")
        assertEquals(null, label.category)
    }

    @Test
    fun balanceAndBiggestWinOverShadowingPhrases() {
        assertEquals(
            AgentIntent.ACCOUNT_BALANCE,
            IntentRouter.route("what is my savings account balance").intent,
        )
        assertEquals(
            AgentIntent.ACCOUNT_BALANCE,
            IntentRouter.route("show me my account balance").intent,
        )
        assertEquals(
            AgentIntent.BIGGEST_EXPENSE,
            IntentRouter.route("what was my biggest expense in my budget").intent,
        )
        val amazon = IntentRouter.route("how much do I spend on Amazon")
        assertEquals(AgentIntent.TRANSACTION_SEARCH, amazon.intent)
        assertEquals("Amazon", amazon.query)
    }

    @Test
    fun greetingsAreConversationalNotFinanceQuestions() {
        assertTrue(IntentRouter.isConversational("hi"))
        assertTrue(IntentRouter.isConversational("hey"))
        assertTrue(IntentRouter.isConversational("Hello!"))
        assertTrue(IntentRouter.isConversational("are you sure"))
        assertTrue(IntentRouter.isConversational("thanks"))
        assertTrue(IntentRouter.isConversational("good morning"))
        assertTrue(!IntentRouter.isConversational("where did my money go"))
        assertTrue(!IntentRouter.isConversational("how much did i spend at coffee"))
        assertTrue(!IntentRouter.isConversational("hey, what is my account balance"))
    }

    @Test
    fun routeDetectsYearReviewAndAccountBalance() {
        assertEquals(
            AgentIntent.YEAR_REVIEW,
            IntentRouter.route("give me my year in review").intent,
        )
        assertEquals(
            AgentIntent.ACCOUNT_BALANCE,
            IntentRouter.route("what is my account balance").intent,
        )
        assertEquals(
            AgentIntent.ACCOUNT_BALANCE,
            IntentRouter.route("how much money do i have in my wallet balance").intent,
        )
    }

    @Test
    fun monthNameSlotResolvesMostRecentOccurrence() {
        val today = java.time.LocalDate.of(2026, 12, 8)
        val november = IntentRouter.dateSlots("how much did i spend in november", today)
        assertEquals(java.time.LocalDate.of(2026, 11, 1), november.first)
        assertEquals(java.time.LocalDate.of(2026, 11, 30), november.second)

        val december = IntentRouter.dateSlots("spending in december", today)
        assertEquals(java.time.LocalDate.of(2026, 12, 1), december.first)
        assertEquals(today, december.second)

        // January seen from December is this year's January (most recent occurrence).
        val january = IntentRouter.dateSlots("in january please", today)
        assertEquals(java.time.LocalDate.of(2026, 1, 1), january.first)
        assertEquals(java.time.LocalDate.of(2026, 1, 31), january.second)
    }
}
