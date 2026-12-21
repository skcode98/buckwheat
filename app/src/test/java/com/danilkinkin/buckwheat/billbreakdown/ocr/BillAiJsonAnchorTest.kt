package com.danilkinkin.buckwheat.billbreakdown.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

// FR-12: model-read amounts must literally appear in the OCR text; a mismatch
// rejects the field and is never "corrected" to a nearby number.
class BillAiJsonAnchorTest {

    private val source = """
        CORNER MART
        Milk 2 x 45.00 90.00
        Bread 30.50
        TOTAL 120.50
        TAX 5.00
    """.trimIndent()

    private fun reply(
        total: String = "120.50",
        tax: String = "5.00",
        unitPrice: String = "45.00",
        lineTotal: String = "90.00",
    ) = """
        {"merchant":"Corner Mart","date":"2026-12-20","total":$total,"tax":$tax,"discount":null,
         "items":[{"name":"Milk","quantity":"2","unitPrice":"$unitPrice","lineTotal":$lineTotal}]}
    """.trimIndent()

    @Test
    fun amountsThatAppearInTheSourceAreKept() {
        val extraction = parseBillAiJson(reply(), source)!!
        assertEquals(0, BigDecimal("120.50").compareTo(extraction.total))
        assertEquals(0, BigDecimal("5.00").compareTo(extraction.tax))
        assertEquals(1, extraction.items.size)
    }

    @Test
    fun inventedAmountsAreRejectedNotCorrected() {
        val extraction = parseBillAiJson(
            reply(total = "999.99", tax = "7.77", lineTotal = "88.88"),
            source,
        )!!
        assertNull(extraction.total)
        assertNull(extraction.tax)
        assertTrue(extraction.items.isEmpty())
        // Merchant/date still parse: only the unverified numbers are dropped.
        assertEquals("Corner Mart", extraction.merchant)
    }

    @Test
    fun withoutSourceTextBehaviourIsUnchanged() {
        val extraction = parseBillAiJson(reply(total = "999.99"))!!
        assertEquals(0, BigDecimal("999.99").compareTo(extraction.total))
    }

    @Test
    fun unitPriceIsDerivedWhenTheModelValueIsNotInTheSource() {
        val extraction = parseBillAiJson(reply(unitPrice = "44.00"), source)!!
        // 44.00 is not in the source; the accepted line total (90.00, qty 2) wins.
        assertEquals(0, BigDecimal("45.00").compareTo(extraction.items.single().unitPrice))
    }
}
