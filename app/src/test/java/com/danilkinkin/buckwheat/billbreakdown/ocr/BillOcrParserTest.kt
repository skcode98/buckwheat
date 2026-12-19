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

    @Test
    fun parsesSampleInvoiceWithoutLeakingInvoiceNumbers() {
        // Reproduces a real scan: "INV# INV2302-0001" used to leak 2302 into the
        // total and become a bogus item, "Tax 2 0.0" added 2 as tax, and the
        // Customer line was picked as the merchant.
        val draft = parse(
            """
            Sample Company
            Date 2023/01/01          Sales
            INV# INV2302-0001
            Sales Invoice
            Customer : TESTING
            Address :
            Tel :
            Email :
            VAT No :
            Item                 Price   Qty    To
            Product ABC          123.00  1      123.0
            Sub-Total            123.0
            Discount             0.0
            Service              0.0
            Tax                  0.0
            Tax 2                0.0
            Grand Total          123.0
            Thank you for your business.
            """.trimIndent(),
        )

        assertEquals("Sample Company", draft.merchantName)
        assertAmount("123.0", draft.extractedTotal)
        // Zero tax/discount lines are filtered out of money tokens, so they may
        // surface as null - what matters is the slot label "2" never counts.
        assertTrue(draft.taxTotal == null || draft.taxTotal!!.signum() == 0)
        assertTrue(draft.discountTotal == null || draft.discountTotal!!.signum() == 0)
        assertEquals(1, draft.items.size)
        assertEquals("Product ABC", draft.items[0].itemName)
        assertEquals(0, BigDecimal.ONE.compareTo(draft.items[0].quantity))
        assertAmount("123.0", draft.items[0].lineTotal)
        assertFalse(BillParseWarning.NO_DATE in draft.warnings)
    }

    @Test
    fun doesNotUseCustomerOrVatLinesAsMerchant() {
        val draft = parse(
            """
            INV# INV2302-0001
            Customer : TESTING
            VAT No :
            Product ABC 123.00
            Grand Total 123.0
            """.trimIndent(),
        )

        assertNull(draft.merchantName)
        assertTrue(BillParseWarning.NO_MERCHANT in draft.warnings)
        assertEquals(1, draft.items.size)
        assertEquals("Product ABC", draft.items[0].itemName)
    }

    // ---- Format walk: ten receipt layouts across common businesses ----

    @Test
    fun parsesDmartSupermarketReceipt() {
        val draft = parse(
            """
            DMART AVENUE SUPERMARTS LTD
            GSTIN: 27AAACA3338G1ZS
            Store: Thane  Date: 15/12/2026  Time: 18:42
            Bill No: 4471
            Aashirvaad Atta 5kg 1 x 245.00 245.00
            8401
            Amul Milk 500ml 2 x 32.00 64.00
            0401
            Lays Classic 52g 1 x 20.00 20.00
            Total Qty: 4
            Sub Total 329.00
            Bill Total 329.00
            Rounding 0.00
            Grand Total 329.00
            Card 329.00
            """.trimIndent(),
        )

        assertEquals("DMART AVENUE SUPERMARTS LTD", draft.merchantName)
        assertAmount("329.00", draft.extractedTotal)
        assertEquals(3, draft.items.size)
    }

    @Test
    fun parsesHotelRestaurantBill() {
        val draft = parse(
            """
            HOTEL SHIV SAGAR
            Date: 16/12/2026
            Masala Dosa 2 x 90.00 180.00
            Filter Coffee 45.00
            CGST 5.62
            SGST 5.62
            Grand Total 236.24
            """.trimIndent(),
        )

        assertEquals("HOTEL SHIV SAGAR", draft.merchantName)
        assertAmount("236.24", draft.extractedTotal)
        assertAmount("11.24", draft.taxTotal)
        assertEquals(2, draft.items.size)
    }

    @Test
    fun parsesSupermarketBill() {
        val draft = parse(
            """
            FRESH MART SUPERMARKET
            Date: 14/12/2026
            Rice 5kg 450.00
            Dal 1kg 120.00
            Oil 1L 180.00
            Sub Total 750.00
            Savings 50.00
            Bill Total 750.00
            """.trimIndent(),
        )

        assertEquals("FRESH MART SUPERMARKET", draft.merchantName)
        assertAmount("750.00", draft.extractedTotal)
        assertEquals(3, draft.items.size)
    }

    @Test
    fun parsesParkingTicket() {
        val draft = parse(
            """
            CITY PARKING LOT
            Vehicle: KA01AB1234
            Date: 17/12/2026
            Entry: 10:15  Exit: 12:20
            Duration 2:05
            Rate 20.00
            Total 40.00
            """.trimIndent(),
        )

        assertEquals("CITY PARKING LOT", draft.merchantName)
        assertAmount("40.00", draft.extractedTotal)
    }

    @Test
    fun parsesFoodStallBill() {
        val draft = parse(
            """
            SHARMA CHAAT CORNER
            Date: 17/12/2026
            Pani Puri 40.00
            Bhel Puri 50.00
            Dahi Bhalla 60.00
            Total 150.00
            Cash 200.00
            Change 50.00
            """.trimIndent(),
        )

        assertEquals("SHARMA CHAAT CORNER", draft.merchantName)
        assertAmount("150.00", draft.extractedTotal)
        assertEquals(3, draft.items.size)
    }

    @Test
    fun parsesFuelPumpSlip() {
        val draft = parse(
            """
            HP PETROL PUMP
            Vehicle: KA05MJ4455
            Speed Petrol
            Rate 104.56
            Qty 12.34 L
            Amount 1260.64
            Total 1260.64
            """.trimIndent(),
        )

        assertEquals("HP PETROL PUMP", draft.merchantName)
        assertAmount("1260.64", draft.extractedTotal)
    }

    @Test
    fun parsesPharmacyBill() {
        val draft = parse(
            """
            MEDPLUS PHARMACY
            Date: 18/12/2026
            Dolo 650 2 x 30.00 60.00
            Batch: AB1234
            Vitamin C 150.00
            Total 210.00
            """.trimIndent(),
        )

        assertEquals("MEDPLUS PHARMACY", draft.merchantName)
        assertAmount("210.00", draft.extractedTotal)
        assertEquals(2, draft.items.size)
        assertEquals("Dolo", draft.items[0].itemName)
        assertEquals(0, BigDecimal("2").compareTo(draft.items[0].quantity))
        assertAmount("60.00", draft.items[0].lineTotal)
    }

    @Test
    fun parsesHotelCheckoutBill() {
        val draft = parse(
            """
            HOTEL RAJ RESIDENCY
            Check-In: 15/12/2026
            Check-Out: 17/12/2026
            Deluxe Room
            Room Charges 2 x 1200.00 2400.00
            Extra Bed 300.00
            GST 290.00
            Grand Total 2990.00
            """.trimIndent(),
        )

        assertEquals("HOTEL RAJ RESIDENCY", draft.merchantName)
        assertAmount("2990.00", draft.extractedTotal)
        assertEquals(2, draft.items.size)
    }

    @Test
    fun parsesCafeBill() {
        val draft = parse(
            """
            CAFE COFFEE DAY
            Date: 19/12/2026
            Cappuccino 180.00
            Brownie 120.00
            CGST 13.50
            SGST 13.50
            Grand Total 327.00
            """.trimIndent(),
        )

        assertEquals("CAFE COFFEE DAY", draft.merchantName)
        assertAmount("327.00", draft.extractedTotal)
        assertAmount("27.00", draft.taxTotal)
        assertEquals(2, draft.items.size)
    }

    @Test
    fun parsesKiranaReceiptWithOcrDigitNoise() {
        val draft = parse(
            """
            SRI BALAJI KIRANA
            Date: 19/12/2026
            Paneer 1S0.00
            Curd 4O.00
            Total 19O.00
            """.trimIndent(),
        )

        assertEquals("SRI BALAJI KIRANA", draft.merchantName)
        assertAmount("190.00", draft.extractedTotal)
        assertEquals(2, draft.items.size)
        assertAmount("150.00", draft.items[0].lineTotal)
        assertFalse(BillParseWarning.ITEM_SUM_MISMATCH in draft.warnings)
    }
}
