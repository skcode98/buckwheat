package com.danilkinkin.buckwheat.billbreakdown.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class BillOcrParserTest {

    private val parser = BillOcrParser()
    private val fallbackDate = Date(1_700_000_000_000L)

    private fun parse(text: String) = parser.parse(
        raw = text,
        fallbackMerchant = null,
        fallbackDate = fallbackDate,
        parentCategory = null,
    )

    private fun assertAmount(expected: String, actual: BigDecimal?) {
        assertNotNull("expected $expected but was null", actual)
        assertEquals(0, BigDecimal(expected).compareTo(actual))
    }

    @Test
    fun parsesClassicIndianGstReceipt() {
        val draft = parse(
            """
            SPICE GARDEN RESTAURANT
            GSTIN: 29ABCDE1234F1Z5
            Date: 12/03/2026
            Bill No: 1024
            Paneer Butter Masala 2 x 180.00 360.00
            Garlic Naan 2 x 45 90
            Masala Chai 30.00
            Subtotal 480.00
            CGST 12.00
            SGST 12.00
            Discount 10.00
            Grand Total 494.00
            Cash 500.00
            Change 6.00
            """.trimIndent(),
        )

        assertEquals("SPICE GARDEN RESTAURANT", draft.merchantName)
        assertAmount("494.00", draft.extractedTotal)
        assertAmount("480.00", draft.subtotal)
        assertAmount("24.00", draft.taxTotal)
        assertAmount("10.00", draft.discountTotal)
        assertEquals(3, draft.items.size)
        assertEquals("Paneer Butter Masala", draft.items[0].itemName)
        assertEquals(0, BigDecimal("2").compareTo(draft.items[0].quantity))
        assertAmount("180.00", draft.items[0].unitPrice)
        assertAmount("360.00", draft.items[0].lineTotal)
        assertEquals("Garlic Naan", draft.items[1].itemName)
        assertAmount("90", draft.items[1].lineTotal)
        assertEquals("Masala Chai", draft.items[2].itemName)
        assertFalse(BillParseWarning.ITEM_SUM_MISMATCH in draft.warnings)
        assertFalse(BillParseWarning.NO_ITEMS in draft.warnings)
        assertFalse(BillParseWarning.NO_TOTAL in draft.warnings)
        assertFalse(BillParseWarning.NO_DATE in draft.warnings)
    }

    @Test
    fun cleansOcrDigitNoiseBeforeParsingAmounts() {
        val draft = parse(
            """
            TEA STALL
            Coffee 1S0.00
            TOTAL 1S0.00
            """.trimIndent(),
        )

        assertEquals(1, draft.items.size)
        assertAmount("150.00", draft.items[0].lineTotal)
        assertAmount("150.00", draft.extractedTotal)
    }

    @Test
    fun reportsNoItemsWhenOnlyHeadersAndTotal() {
        val draft = parse(
            """
            SHOP
            TOTAL 100.00
            """.trimIndent(),
        )

        assertTrue(draft.items.isEmpty())
        assertTrue(BillParseWarning.NO_ITEMS in draft.warnings)
        assertAmount("100.00", draft.extractedTotal)
    }

    @Test
    fun flagsItemSumMismatchWithoutAdjustingTotal() {
        val draft = parse(
            """
            KIRANA STORE
            Sugar 40.00
            Rice 100.00
            TOTAL 90.00
            """.trimIndent(),
        )

        assertAmount("90.00", draft.extractedTotal)
        assertTrue(BillParseWarning.ITEM_SUM_MISMATCH in draft.warnings)
    }

    @Test
    fun discountsAndTaxAreIncludedInExpectedTotal() {
        val draft = parse(
            """
            CAFE
            Pizza 200.00
            GST 18.00
            Discount 20.00
            TOTAL 198.00
            """.trimIndent(),
        )

        assertAmount("18.00", draft.taxTotal)
        assertAmount("20.00", draft.discountTotal)
        assertFalse(BillParseWarning.ITEM_SUM_MISMATCH in draft.warnings)
    }

    @Test
    fun flagsAmbiguousPriceWhenManyAmountsOnItemLine() {
        val draft = parse(
            """
            STORE
            Widget 10 20 30
            """.trimIndent(),
        )

        assertEquals(1, draft.items.size)
        assertAmount("30", draft.items[0].lineTotal)
        assertTrue(BillParseWarning.AMBIGUOUS_PRICE in draft.warnings)
    }

    @Test
    fun keepsFallbackDateAndMarksItMissing() {
        val draft = parse("Coffee 30.00\nTOTAL 30.00")

        assertEquals(fallbackDate, draft.billDate)
        assertTrue(BillParseWarning.NO_DATE in draft.warnings)
        assertTrue(BillParseWarning.NO_MERCHANT in draft.warnings)
        assertNull(draft.merchantName)
    }
}
