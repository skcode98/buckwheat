package com.danilkinkin.buckwheat.agent.tools

import com.danilkinkin.buckwheat.agent.chart.ChartSpec
import com.danilkinkin.buckwheat.agent.chart.ChartSeries
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NumberGuardTest {

    private fun facts(): JSONObject = JSONObject()
        .put("totalSpent", 600.0)
        .put("spentPercent", 93.0)
        .put("from", "2026-08-01")
        .put("to", "2026-08-10")

    @Test
    fun acceptsNumbersFromFacts() {
        val text = "You spent 600.00 this month, which is 93% of your budget."
        assertEquals(text, NumberGuard.guardOrNull(text, facts(), null))
    }

    @Test
    fun rejectsNumberAttachedToWrongNamedEntry() {
        // 250.00 exists in the facts (recent transaction) but is NOT Food's total:
        // attaching it to Food must fail even though the number itself is allowed.
        val withEntries = JSONObject(facts().toString()).put(
            "categories",
            org.json.JSONArray()
                .put(JSONObject().put("name", "FOOD").put("total", "4606.00")),
        )
        assertNull(NumberGuard.guardOrNull("Food was 250.00 this month.", withEntries, null))
        val ok = "Food was 4606.00 this month."
        assertEquals(ok, NumberGuard.guardOrNull(ok, withEntries, null))
    }

    @Test
    fun acceptsNumbersFromContextPack() {
        // The model gets a nested "context" object (period totals, recent txns):
        // numbers inside it must be allowed, numbers outside it still rejected.
        val withContext = JSONObject(facts().toString()).put(
            "context",
            JSONObject()
                .put("spentLast30Days", "4599.00")
                .put("windowDays", 30)
                .put(
                    "recentTransactions",
                    org.json.JSONArray()
                        .put(JSONObject().put("amount", "250.00").put("comment", "COFFEE SHOP UPI")),
                ),
        )
        val text = "In the last 30 days you spent 4599.00, including 250.00 at COFFEE SHOP UPI."
        assertEquals(text, NumberGuard.guardOrNull(text, withContext, null))

        val invented = "In the last 30 days you spent 4599.00 and also 7777.00 elsewhere."
        assertNull(NumberGuard.guardOrNull(invented, withContext, null))
    }

    @Test
    fun rejectsInventedNumber() {
        val text = "You spent 999 dollars this month."
        assertNull(NumberGuard.guardOrNull(text, facts(), null))
    }

    @Test
    fun acceptsTextWithoutNumbers() {
        val text = "You are well within your budget."
        assertEquals(text, NumberGuard.guardOrNull(text, facts(), null))
    }

    @Test
    fun acceptsDateComponentsFromFacts() {
        val text = "On 2026-08-01 you started the period."
        assertNotNull(NumberGuard.guardOrNull(text, facts(), null))
    }

    @Test
    fun acceptsRoundedValuesWithinTolerance() {
        // Rounding-only tolerance: 600.4 may be displayed as the fact 600.00 rounded,
        // but 605 is a different amount, not a rounding of it.
        assertNotNull(NumberGuard.guardOrNull("About 600 in total.", facts(), null))
        assertNull(NumberGuard.guardOrNull("About 605 in total.", facts(), null))
        assertNull(NumberGuard.guardOrNull("About 700 in total.", facts(), null))
    }

    @Test
    fun rejectsSignFlippedAmount() {
        assertNull(NumberGuard.guardOrNull("You spent -600 this month.", facts(), null))
    }

    @Test
    fun rejectsNearMissAmount() {
        // 999 is not a rounding of 1000.
        val f = JSONObject().put("budget", 1000.0)
        assertNull(NumberGuard.guardOrNull("Your budget is 999.", f, null))
        assertNotNull(NumberGuard.guardOrNull("Your budget is 1000.", f, null))
    }

    @Test
    fun rejectsSwappedBudgetAndSpent() {
        val f = JSONObject()
            .put("budget", 2000.0)
            .put("spent", 600.0)
            .put("remaining", 1400.0)
            .put("dailyBudget", 65.0)
        // 600 exists in the facts, but it is the spent amount, not the budget.
        assertNull(NumberGuard.guardOrNull("Your budget is 600.", f, null))
        assertNull(NumberGuard.guardOrNull("Your budget is 1400.", f, null))
        assertNotNull(
            NumberGuard.guardOrNull(
                "Your budget is 2000, you spent 600, remaining 1400.",
                f,
                null,
            )
        )
    }

    @Test
    fun dailyBudgetIsJudgedAgainstDailyFieldNotBudget() {
        val f = JSONObject()
            .put("budget", 2000.0)
            .put("spent", 600.0)
            .put("dailyBudget", 65.0)
        assertNotNull(NumberGuard.guardOrNull("Your daily budget is 65.", f, null))
        assertNull(NumberGuard.guardOrNull("Your daily budget is 2000.", f, null))
    }

    @Test
    fun acceptsChartValues() {
        val chart = ChartSpec(
            kind = "bar",
            title = "Spent",
            labels = listOf("Food"),
            series = listOf(ChartSeries("Spent", listOf(42.0))),
        )
        assertNotNull(NumberGuard.guardOrNull("Food cost 42 in total.", null, chart))
    }

    @Test
    fun validatedPrefixHoldsBackUnverifiedTail() {
        val f = JSONObject().put("budget", 2000.0).put("spent", 600.0)
        // Complete valid sentence passes; the invented-number sentence stops the prefix.
        assertEquals(
            "You spent 600.",
            NumberGuard.validatedPrefix("You spent 600. You invented 999 here. More.", f, null),
        )
        // A label-swapped first sentence blocks everything after it too.
        assertEquals(
            "",
            NumberGuard.validatedPrefix("Your budget is 600. You spent 600.", f, null),
        )
        // Decimal points are not sentence ends.
        assertEquals(
            "Total is 600.00. Done.",
            NumberGuard.validatedPrefix("Total is 600.00. Done.", f, null),
        )
        // An unfinished trailing sentence is held back.
        assertEquals(
            "You spent 600.",
            NumberGuard.validatedPrefix("You spent 600. And then you", f, null),
        )
    }

    @Test
    fun blankTextIsRejected() {
        assertNull(NumberGuard.guardOrNull("   ", facts(), null))
    }

    @Test
    fun templateRendersFactNumbers() {
        val text = AnswerTemplates.render(AgentIntent.SPEND_SUMMARY, facts(), "USD")

        assertTrue(text.contains("600.00"))
        assertTrue(text.contains("2026-08-01"))
    }

    @Test
    fun moneyStoredAsStringKeepsCents() {
        // AgentTools stores money as scale-2 strings; templates and guard must read them
        // without going through a lossy Double.
        val f = JSONObject()
            .put("budget", "1234.56")
            .put("spent", "234.56")
            .put("remaining", "1000.00")
            .put("dailyBudget", "40.00")
            .put("periodStart", "2026-08-01")
            .put("periodFinish", "2026-08-31")
        val text = AnswerTemplates.render(AgentIntent.BUDGET_STATUS, f, "USD")
        assertTrue(text.contains("1234.56"))
        assertTrue(text.contains("234.56"))
        assertNotNull(NumberGuard.guardOrNull("Your budget is 1234.56.", f, null))
        assertNull(NumberGuard.guardOrNull("Your budget is 1200.", f, null))
    }
}
