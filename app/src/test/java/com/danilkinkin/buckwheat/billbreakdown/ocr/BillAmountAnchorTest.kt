package com.danilkinkin.buckwheat.billbreakdown.ocr

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class BillAmountAnchorTest {

    @Test
    fun plainIntegerAndDecimalReadings() {
        val amounts = BillAmountAnchor.amountsIn("Milk 120\nBread 45.50")
        assertTrue(BillAmountAnchor.isAnchored(BigDecimal("120"), amounts))
        assertTrue(BillAmountAnchor.isAnchored(BigDecimal("120.00"), amounts))
        assertTrue(BillAmountAnchor.isAnchored(BigDecimal("45.5"), amounts))
        assertFalse(BillAmountAnchor.isAnchored(BigDecimal("46"), amounts))
    }

    @Test
    fun groupingSeparatorsNormalize() {
        val amounts = BillAmountAnchor.amountsIn("TOTAL 1,299.00\nSUBTOTAL 1 299\nEU 1.299,00")
        assertTrue(BillAmountAnchor.isAnchored(BigDecimal("1299"), amounts))
        assertTrue(BillAmountAnchor.isAnchored(BigDecimal("1299.00"), amounts))
    }

    @Test
    fun centsMustMatchWhenTheSourceHasCents() {
        val amounts = BillAmountAnchor.amountsIn("TOTAL 1299.50")
        assertTrue(BillAmountAnchor.isAnchored(BigDecimal("1299.50"), amounts))
        // An integer-only prefix is NOT the same amount.
        assertFalse(BillAmountAnchor.isAnchored(BigDecimal("1299"), amounts))
    }

    @Test
    fun sourceWithoutNumbersAnchorsNothing() {
        assertTrue(BillAmountAnchor.amountsIn("no prices here").isEmpty())
    }
}
