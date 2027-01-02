package com.danilkinkin.buckwheat.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class SavedFilterSpecTest {
    @Test
    fun roundTripPreservesFields() {
        val spec = SavedFilterSpec(
            searchQuery = "coffee",
            amountMin = "10.50",
            amountMax = "99.00",
            categoryKey = "FOOD",
            dateFrom = "2026-01-01",
            dateTo = "2026-01-31",
            tagWords = "#work #trip",
            budgetOnly = true,
            showAllPeriods = true,
        )
        val decoded = SavedFilterSpec.fromJsonString(spec.toJsonString())
        assertEquals(spec, decoded)
        assertEquals(BigDecimal("10.50"), decoded.amountMinDecimal())
        assertEquals(BigDecimal("99.00"), decoded.amountMaxDecimal())
        assertEquals("2026-01-01", decoded.dateFromLocal().toString())
    }

    @Test
    fun invalidOrMissingValuesFallbackSafely() {
        val decoded = SavedFilterSpec.fromJsonString("{\"v\":1,\"searchQuery\":\"x\",\"amountMin\":\"nope\",\"dateFrom\":\"bad\"}")
        assertEquals("x", decoded.searchQuery)
        assertNull(decoded.amountMinDecimal())
        assertNull(decoded.dateFromLocal())
        assertEquals("", decoded.tagWords)

        val broken = SavedFilterSpec.fromJsonString("not json")
        assertEquals(SavedFilterSpec(), broken)
    }
}
