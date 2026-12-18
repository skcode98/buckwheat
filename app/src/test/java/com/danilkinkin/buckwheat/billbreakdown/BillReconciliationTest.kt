package com.danilkinkin.buckwheat.billbreakdown

import com.danilkinkin.buckwheat.billbreakdown.data.BillItem
import com.danilkinkin.buckwheat.billbreakdown.util.ReconciliationStatus
import com.danilkinkin.buckwheat.billbreakdown.util.reconcile
import com.danilkinkin.buckwheat.billbreakdown.util.suggestCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class BillReconciliationTest {

    private fun item(total: String) = BillItem(
        billDetailId = 1,
        itemName = "x",
        unitPrice = BigDecimal(total),
        lineTotal = BigDecimal(total),
    )

    @Test
    fun emptyItemsAreNotAReconciliation() {
        val result = reconcile(BigDecimal("100"), emptyList(), null, null)
        assertEquals(ReconciliationStatus.EMPTY, result.status)
    }

    @Test
    fun matchedWithinOneCent() {
        val result = reconcile(BigDecimal("100.00"), listOf(item("99.99")), null, null)
        assertEquals(ReconciliationStatus.MATCHED, result.status)
    }

    @Test
    fun mismatchBeyondOneCent() {
        val result = reconcile(BigDecimal("100.00"), listOf(item("90.00")), null, null)
        assertEquals(ReconciliationStatus.MISMATCH, result.status)
        assertEquals(BigDecimal("10.00"), result.difference)
    }

    @Test
    fun expectedTotalIncludesTaxAndDiscount() {
        val result = reconcile(
            parentAmount = BigDecimal("118"),
            items = listOf(item("100")),
            tax = BigDecimal("20"),
            discount = BigDecimal("2"),
        )
        assertEquals(BigDecimal("118"), result.expectedTotal)
        assertEquals(ReconciliationStatus.MATCHED, result.status)
    }

    @Test
    fun categorySuggestionPriority() {
        assertEquals("Groceries", suggestCategory("Groceries", listOf("Groceries"), "Food"))
        assertEquals("Dairy", suggestCategory("Amul Dairy Milk", listOf("Dairy"), "Food"))
        // Offline keyword classifier: "milk" maps to FOOD.
        assertEquals("FOOD", suggestCategory("Milk 500ml", emptyList(), null))
        // Parent category fallback when nothing matches.
        assertEquals("Shopping", suggestCategory("Widget", emptyList(), "Shopping"))
        assertNull(suggestCategory("Widget", emptyList(), null))
    }
}
