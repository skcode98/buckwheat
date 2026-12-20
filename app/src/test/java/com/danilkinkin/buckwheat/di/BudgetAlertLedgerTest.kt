package com.danilkinkin.buckwheat.di

import org.junit.Assert.assertEquals
import org.junit.Test

class BudgetAlertLedgerTest {

    @Test
    fun `ledger round-trips`() {
        val ledger = mapOf(80 to 20_000L, 100 to 20_000L)
        assertEquals(ledger, parseBudgetAlertNotified(serializeBudgetAlertNotified(ledger)))
    }

    @Test
    fun `ledger is ordered by alert id`() {
        assertEquals(
            "80@7;100@7",
            serializeBudgetAlertNotified(mapOf(100 to 7L, 80 to 7L)),
        )
    }

    @Test
    fun `empty ledger serializes to empty`() {
        assertEquals("", serializeBudgetAlertNotified(emptyMap()))
        assertEquals(emptyMap<Int, Long>(), parseBudgetAlertNotified(null))
        assertEquals(emptyMap<Int, Long>(), parseBudgetAlertNotified(""))
    }

    @Test
    fun `ledger drops malformed and unknown entries`() {
        assertEquals(
            mapOf(80 to 5L),
            parseBudgetAlertNotified("80@5;garbage;100@x;70@5;80@-1;@5;100@"),
        )
    }
}
