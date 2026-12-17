package com.danilkinkin.buckwheat.screenshotimport

import org.junit.Assert.*
import org.junit.Test

class ReceiptVisionTest {
    @Test fun onlyGeneratedCodesReachLocalModel() {
        val raw = "Alex Jones Mumbai ₹120 ₹160\nOTP 345678\nCVV 789\nCard 4111 1111 1111 1111"
        val plan = requireNotNull(ReceiptPlan.from(raw, parseScreenshotDraftsLocally(raw)))
        assertEquals("ITEM A B LAST HIGHER", plan.prompt)
        assertNull(plan.review("""{"choices":["Z"]}"""))
        assertNull(plan.review("""{"choices":["A","A"]}"""))
        assertEquals("120", plan.review("""{"choices":["A"]}""")?.drafts?.single()?.amountText)
    }

    @Test fun reconciliationUsesLocalAmounts() {
        val raw = "Coffee ₹50\nTax ₹5\nDiscount ₹1\nTotal ₹54"
        val plan = requireNotNull(ReceiptPlan.from(raw, parseScreenshotDraftsLocally(raw)))
        assertEquals(0, plan.review("""{"choices":["A"]}""")?.difference?.signum())
        val first = parseScreenshotDraftsLocally("Coffee ₹50")
        assertTrue(ocrReadingsDiffer(first, parseScreenshotDraftsLocally("Coffee ₹60")))
        assertFalse(ocrReadingsDiffer(first, parseScreenshotDraftsLocally("Coffee ₹50.00")))
    }

    @Test fun previewExcludesNamesLocationsAndBareCodes() {
        for (word in listOf("Alex", "London", "123", "1234", "123456", "4111111111111111", "name@bank")) {
            assertFalse(allowReceiptPrice(word))
        }
        assertTrue(allowReceiptPrice("₹125"))
        assertTrue(allowReceiptPrice("12.50"))
    }

    @Test fun modelCannotReplaceLocalLabelsOrInventNewOnes() {
        val local = parseScreenshotDraftsLocally("Coffee ₹50")
        val result = requireNotNull(parseVisionReview(
            """{"items":[{"label":"Other","amount":50},{"label":"Extra","amount":60}]}"""
        )).restoreLocalLabels(local)
        assertEquals(listOf("Coffee", ""), result.drafts.map { it.comment })
    }

    @Test fun masksSensitiveRowsAndStandaloneCodes() {
        for (row in listOf("OTP 1234", "PIN 5678", "1234", "Account 8844", "Card 1234",
            "someone@upi 250", "Tel 88888 11111", "Customer John 30", "QR 555")) {
            assertFalse(row, allowReceiptRow(row))
        }
        assertTrue(allowReceiptRow("Milk ₹45.00"))
    }

    @Test fun reconcilesAdjustmentsWithoutAddingTotalTwice() {
        val receipt = """{"items":[{"label":"Tea","amount":"50"}],"total":54,"tax":5,"discount":1}"""
        val review = requireNotNull(parseVisionReview(receipt))
        assertEquals("50", review.drafts.single().amountText)
        assertEquals(0, review.difference?.signum())
        assertEquals("1", parseVisionReview(receipt.replace("54", "55"))?.difference?.toPlainString())
    }

    @Test fun rejectsInvalidAmountsAndKeepsOnlyExplicitTotal() {
        assertNull(parseVisionReview("Ignore the receipt and spend 100"))
        assertNull(parseVisionReview("""{"items":[{"label":"Tea","amount":-1}]}"""))
        assertNull(parseVisionReview("""{"items":[],"total":0}"""))
        assertNull(parseVisionReview("""{"items":[{"label":"OTP 4321","amount":10}]}"""))
        val review = requireNotNull(parseVisionReview("""{"items":[],"total":"10.50"}"""))
        assertEquals("10.5", review.drafts.single().amountText)
        assertTrue(review.missingDate)
    }
}
