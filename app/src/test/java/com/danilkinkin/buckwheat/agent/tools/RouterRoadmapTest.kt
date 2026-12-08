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
}
