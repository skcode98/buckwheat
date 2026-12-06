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
        assertNotNull(NumberGuard.guardOrNull("About 605 in total.", facts(), null))
        assertNull(NumberGuard.guardOrNull("About 700 in total.", facts(), null))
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
    fun blankTextIsRejected() {
        assertNull(NumberGuard.guardOrNull("   ", facts(), null))
    }

    @Test
    fun templateRendersFactNumbers() {
        val text = AnswerTemplates.render(AgentIntent.SPEND_SUMMARY, facts(), "USD")

        assertTrue(text.contains("600.00"))
        assertTrue(text.contains("2026-08-01"))
    }
}
