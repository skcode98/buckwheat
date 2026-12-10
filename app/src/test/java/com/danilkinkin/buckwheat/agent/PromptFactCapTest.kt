package com.danilkinkin.buckwheat.agent

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptFactCapTest {

    @Test
    fun fitsWithinBudgetUnchanged() {
        val facts = JSONObject().put("totalSpent", "600.00")
        val out = PromptFactCap.capped(facts, 4200)
        assertEquals(facts.toString(), out)
    }

    @Test
    fun oversizedStaysValidJsonWithinBudget() {
        val txns = JSONArray()
        repeat(200) { i ->
            txns.put(
                JSONObject()
                    .put("date", "2026-12-01")
                    .put("comment", "MERCHANT NUMBER $i WITH A LONG DESCRIPTION")
                    .put("amount", "123.45")
                    .put("type", "SPENT"),
            )
        }
        val facts = JSONObject()
            .put("totalSpent", "999.99")
            .put("transactions", txns)
            .put("context", JSONObject().put("recent", txns))

        val out = PromptFactCap.capped(facts, 4200)

        assertTrue("length ${out.length} exceeds budget", out.length <= 4200)
        val parsed = JSONObject(out) // must parse: old raw.take() cut produced invalid JSON
        assertTrue(parsed.getBoolean("_truncated"))
        assertEquals("999.99", parsed.getString("totalSpent"))
    }

    @Test
    fun hugeSingleFieldFallsBackToFlagOnlyValidJson() {
        val facts = JSONObject().put("blob", "x".repeat(10_000))
        val out = PromptFactCap.capped(facts, 4200)
        assertTrue(out.length <= 4200)
        assertTrue(JSONObject(out).getBoolean("_truncated"))
    }
}
