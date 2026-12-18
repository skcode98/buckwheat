package com.danilkinkin.buckwheat.billbreakdown.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class BillScanMergeTest {

    private val date = Date(1_700_000_000_000L)

    private fun rulesDraft(
        merchant: String? = null,
        total: String? = null,
        items: List<BillItemDraft> = emptyList(),
        warnings: List<BillParseWarning> = emptyList(),
    ) = BillDraft(
        merchantName = merchant,
        billDate = date,
        extractedTotal = total?.let(::BigDecimal),
        subtotal = null,
        taxTotal = null,
        discountTotal = null,
        items = items,
        warnings = warnings,
    )

    private fun item(name: String, price: String, confidence: Double = 0.9) = BillItemDraft(
        itemName = name,
        unitPrice = BigDecimal(price),
        lineTotal = BigDecimal(price),
        confidenceScore = confidence,
    )

    private fun ai(
        merchant: String? = null,
        aiDate: Date? = null,
        total: String? = null,
        tax: String? = null,
        discount: String? = null,
        items: List<BillAiItem> = emptyList(),
    ) = BillAiExtraction(
        merchant = merchant,
        date = aiDate,
        total = total?.let(::BigDecimal),
        tax = tax?.let(::BigDecimal),
        discount = discount?.let(::BigDecimal),
        items = items,
    )

    @Test
    fun aiFillsMissingItemsAndTotal() {
        val base = rulesDraft(warnings = listOf(BillParseWarning.NO_ITEMS, BillParseWarning.NO_TOTAL))
        val merged = BillReceiptScanner.mergeDraft(
            base,
            ai(
                merchant = "AI Shop",
                total = "60.00",
                items = listOf(BillAiItem("Coffee", BigDecimal.ONE, BigDecimal("60.00"), BigDecimal("60.00"))),
            ),
        )

        assertEquals("AI Shop", merged.merchantName)
        assertEquals(1, merged.items.size)
        assertTrue(merged.items[0].aiAssisted)
        assertEquals(BigDecimal("0.6"), BigDecimal.valueOf(merged.items[0].confidenceScore).setScale(1))
        assertFalse(BillParseWarning.NO_ITEMS in merged.warnings)
        assertFalse(BillParseWarning.NO_TOTAL in merged.warnings)
        assertFalse(BillParseWarning.ITEM_SUM_MISMATCH in merged.warnings)
    }

    @Test
    fun rulesItemsAreKeptAndAiDuplicatesDropped() {
        val base = rulesDraft(
            merchant = "Rule Shop",
            total = "100.00",
            items = listOf(item("Masala Chai", "30"), item("Naan", "20")),
        )
        val merged = BillReceiptScanner.mergeDraft(
            base,
            ai(
                merchant = "AI Shop",
                total = "999.00",
                items = listOf(
                    BillAiItem("masala  chai", BigDecimal.ONE, BigDecimal("30"), BigDecimal("30")),
                    BillAiItem("Paneer", BigDecimal.ONE, BigDecimal("60"), BigDecimal("60")),
                ),
            ),
        )

        assertEquals("Rule Shop", merged.merchantName)
        assertEquals(BigDecimal("100.00"), merged.extractedTotal)
        assertEquals(listOf("Masala Chai", "Naan", "Paneer"), merged.items.map { it.itemName })
        assertTrue(merged.items.last().aiAssisted)
        assertTrue(BillParseWarning.ITEM_SUM_MISMATCH in merged.warnings)
    }

    @Test
    fun aiDateOnlyFillsWhenRulesDateMissing() {
        val missing = rulesDraft(warnings = listOf(BillParseWarning.NO_DATE))
        val aiDate = Date(date.time + 86_400_000L)
        val filled = BillReceiptScanner.mergeDraft(missing, ai(aiDate = aiDate))
        assertEquals(aiDate, filled.billDate)
        assertFalse(BillParseWarning.NO_DATE in filled.warnings)

        val kept = BillReceiptScanner.mergeDraft(missing, ai())
        assertEquals(date, kept.billDate)
        assertTrue(BillParseWarning.NO_DATE in kept.warnings)
    }

    @Test
    fun needsAiOnlyForIncompleteOrLowConfidenceDrafts() {
        assertFalse(BillReceiptScanner.needsAi(rulesDraft(total = "10", items = listOf(item("A", "10")))))
        assertTrue(BillReceiptScanner.needsAi(rulesDraft(total = "10")))
        assertTrue(BillReceiptScanner.needsAi(rulesDraft(items = listOf(item("A", "10")))))
        assertTrue(
            BillReceiptScanner.needsAi(
                rulesDraft(total = "10", items = listOf(item("A", "10", confidence = 0.3))),
            ),
        )
    }
}
