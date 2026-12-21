package com.danilkinkin.buckwheat.billbreakdown.ocr

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

class BillItemDraftAmountTest {

    private fun item(
        quantity: BigDecimal = BigDecimal.ONE,
        unitPrice: BigDecimal = BigDecimal.ONE,
        lineTotal: BigDecimal = BigDecimal.ONE,
    ) = BillItemDraft(
        itemName = "Milk",
        quantity = quantity,
        unitPrice = unitPrice,
        lineTotal = lineTotal,
    )

    @Test
    fun amountEditKeepsUnitPriceConsistentWithQuantity() {
        val updated = item(quantity = BigDecimal("4")).withLineTotal(BigDecimal("10.00"))

        assertEquals(BigDecimal("10.00"), updated.lineTotal)
        assertEquals(BigDecimal("2.50"), updated.unitPrice)
        assertEquals(BigDecimal("4"), updated.quantity)
    }

    @Test
    fun amountEditRoundsDerivedUnitPriceToTwoDecimals() {
        val updated = item(quantity = BigDecimal("3")).withLineTotal(BigDecimal("10.00"))

        assertEquals(BigDecimal("3.33"), updated.unitPrice)
    }

    @Test
    fun amountEditKeepsUnitPriceWhenQuantityIsNotPositive() {
        val updated = item(quantity = BigDecimal.ZERO, unitPrice = BigDecimal("7.00"))
            .withLineTotal(BigDecimal("9.00"))

        assertEquals(BigDecimal("9.00"), updated.lineTotal)
        assertEquals(BigDecimal("7.00"), updated.unitPrice)
    }

    @Test
    fun amountEditLeavesOtherFieldsUntouched() {
        val original = item().copy(suggestedCategory = "Food", confidenceScore = 0.4, aiAssisted = true)
        val updated = original.withLineTotal(BigDecimal("12.34"))

        assertEquals("Milk", updated.itemName)
        assertEquals("Food", updated.suggestedCategory)
        assertEquals(0.4, updated.confidenceScore, 0.0)
        assertEquals(true, updated.aiAssisted)
    }
}
