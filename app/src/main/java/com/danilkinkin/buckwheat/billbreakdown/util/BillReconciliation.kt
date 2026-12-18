package com.danilkinkin.buckwheat.billbreakdown.util

import com.danilkinkin.buckwheat.billbreakdown.data.BillItem
import java.math.BigDecimal
import java.math.RoundingMode

// Pure comparison between the parent expense amount and the bill's item total.
// It only returns a value: nothing here can mutate the parent transaction.
enum class ReconciliationStatus { EMPTY, MATCHED, MISMATCH }

data class BillReconciliation(
    val parentAmount: BigDecimal,
    val itemsTotal: BigDecimal,
    val taxTotal: BigDecimal,
    val discountTotal: BigDecimal,
    val expectedTotal: BigDecimal, // items + tax - discount
    val difference: BigDecimal,   // parent - expected
    val status: ReconciliationStatus,
)

private val CENT = BigDecimal("0.01")

fun reconcile(
    parentAmount: BigDecimal,
    items: List<BillItem>,
    tax: BigDecimal?,
    discount: BigDecimal?,
): BillReconciliation {
    val itemsTotal = items.fold(BigDecimal.ZERO) { acc, item -> acc + item.lineTotal }
    val taxTotal = tax ?: BigDecimal.ZERO
    val discountTotal = discount ?: BigDecimal.ZERO
    val expected = itemsTotal + taxTotal - discountTotal
    val difference = parentAmount - expected
    val status = when {
        items.isEmpty() -> ReconciliationStatus.EMPTY
        difference.abs().setScale(2, RoundingMode.HALF_UP) <= CENT -> ReconciliationStatus.MATCHED
        else -> ReconciliationStatus.MISMATCH
    }
    return BillReconciliation(
        parentAmount = parentAmount,
        itemsTotal = itemsTotal,
        taxTotal = taxTotal,
        discountTotal = discountTotal,
        expectedTotal = expected,
        difference = difference,
        status = status,
    )
}
