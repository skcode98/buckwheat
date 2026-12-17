package com.danilkinkin.buckwheat.screenshotimport

import com.danilkinkin.buckwheat.keyboard.VoiceInputResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Calendar

class ScreenshotSpendImportTest {
    @Test
    fun pairsPriceColumnsByHeightWithoutCombiningNeighbouringRows() {
        val rows = orderReceiptLines(listOf(
            OcrLine("Coffee", 0, 10, 60, 30),
            OcrLine("Bread", 0, 32, 60, 52),
            OcrLine("₹45", 110, 33, 150, 51),
            OcrLine("₹120", 110, 12, 150, 30),
        ))
        assertEquals("Coffee ₹120\nBread ₹45", rows)
    }

    @Test
    fun paidAmountWinsOverRunningBalanceAndSecurityCodes() {
        val text = "Paid to Cafe ₹120 Avl Bal ₹4,300\nOTP 123456\nPIN 9876\nCVV 345"
        val draft = parseScreenshotDraftsLocally(text, now).single()
        assertAmount("120", draft.amount)
        assertEquals("Cafe", draft.comment)
        assertFalse(redactSensitiveText(text).contains("123456"))
    }

    @Test
    fun failedPaymentsAndSplitSecurityCodesAreNotSpends() {
        assertTrue(parseScreenshotDraftsLocally("Payment failed ₹125\nOTP\n123456", now).isEmpty())
    }

    @Test
    fun localModelSeesAmbiguousPricesBeforeLongReceiptContext() {
        val text = "Store address\n".repeat(200) + "Coffee ₹120 ₹160"
        val evidence = localScreenshotEvidence(text, "Coffee ₹120 ₹160")
        assertTrue(evidence.startsWith("Coffee ₹120 ₹160"))
        assertTrue(buildScreenshotUserPrompt(evidence).length <= 2000)
    }

    @Test
    fun cloudEvidenceExcludesUnrelatedRowsAndIdentifiers() {
        val text = "Coffee ₹120 ₹160\nBread ₹40\nAccount 43218765\nEmail person@example.org"
        val evidence = screenshotCloudEvidence(text, parseScreenshotDraftsLocally(text, now))
        assertEquals("Coffee ₹120 ₹160", evidence)
    }

    @Test
    fun ambiguousRowAllowsOnlyItsOwnPrintedPrices() {
        val source = parseScreenshotDraftsLocally("Coffee ₹120 ₹160\nBread ₹40", now)
        assertTrue(localDraftsNeedAi(source))
        val correction = source.first().copy(amount = BigDecimal("120.00"))
        val result = groundedScreenshotDrafts(listOf(correction), source)
        assertEquals(listOf("120", "40"), result.map { it.amountText })
    }

    @Test
    fun aiCannotInventAmountsOrRepeatOneSourceRow() {
        val source = parseScreenshotDraftsLocally("Coffee ₹120\nBalance ₹999", now)
        val good = source.single()
        val bad = good.copy(amount = BigDecimal("999"))
        assertEquals(listOf(good), groundedScreenshotDrafts(listOf(bad, good, good), source))
    }


    private val now: java.util.Date = Calendar.getInstance().apply {
        set(2026, Calendar.AUGUST, 5, 10, 30, 0)
        set(Calendar.MILLISECOND, 0)
    }.time

    private fun assertAmount(expected: String, actual: BigDecimal) {
        assertEquals(0, BigDecimal(expected).compareTo(actual))
    }

    private fun assertDate(year: Int, month: Int, day: Int, date: java.util.Date) {
        val calendar = Calendar.getInstance().apply { time = date }
        assertEquals(year, calendar.get(Calendar.YEAR))
        assertEquals(month, calendar.get(Calendar.MONTH))
        assertEquals(day, calendar.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun `normalizeOcrText trims collapses blank lines and normalizes newlines`() {
        val raw = "  Coffee  20  \r\n\r\n  \nLunch 150\rTaxi\t300  "
        val normalized = normalizeOcrText(raw)
        assertEquals("Coffee  20\nLunch 150\nTaxi\t300", normalized)
    }

    @Test
    fun `normalizeOcrText empty returns empty`() {
        assertEquals("", normalizeOcrText(" \n  \r\n "))
    }

    @Test
    fun `amount parser handles currency thousands and decimal commas`() {
        assertAmount("1234.56", parseScreenshotAmount("1,234.56")!!)
        assertAmount("1234.56", parseScreenshotAmount("1.234,56")!!)
        assertAmount("12.50", parseScreenshotAmount("12,50")!!)
        assertAmount("1234", parseScreenshotAmount("1,234")!!)
        assertAmount("1249", parseScreenshotAmount("₹1,249.00")!!)
    }

    @Test
    fun `draftsFromVoiceResults parses valid positive amounts and trims comment`() {
        val cal = Calendar.getInstance().apply { set(2026, Calendar.AUGUST, 5, 10, 30, 0); set(Calendar.MILLISECOND, 0) }
        val results = listOf(
            VoiceInputResult(amount = "20", comment = " tea ", date = cal.time),
            VoiceInputResult(amount = "150.50", comment = "lunch", date = cal.time),
            VoiceInputResult(amount = "1,234", comment = "shopping", date = cal.time),
            VoiceInputResult(amount = "12,50", comment = "snack", date = cal.time),
        )
        val drafts = draftsFromVoiceResults(results)
        assertEquals(4, drafts.size)
        assertAmount("20", drafts[0].amount)
        assertEquals("tea", drafts[0].comment)
        assertAmount("150.50", drafts[1].amount)
        assertAmount("1234", drafts[2].amount)
        assertAmount("12.50", drafts[3].amount)
    }

    @Test
    fun `draftsFromVoiceResults drops invalid zero and non-numeric amounts`() {
        val results = listOf(
            VoiceInputResult(amount = "0", comment = "zero", date = now),
            VoiceInputResult(amount = "0.00", comment = "zero-decimal", date = now),
            VoiceInputResult(amount = "abc", comment = "bad", date = now),
            VoiceInputResult(amount = "", comment = "empty", date = now),
            VoiceInputResult(amount = "42", comment = "ok", date = now),
        )
        val drafts = draftsFromVoiceResults(results)
        assertEquals(1, drafts.size)
        assertAmount("42", drafts[0].amount)
        assertEquals("ok", drafts[0].comment)
    }

    @Test
    fun `local parser reads receipt items and ignores totals and tax`() {
        val text = """
            CAFE MOCHA
            GSTIN: 29ABCDE1234F1Z5
            05 Aug 2026
            Coffee 120.00
            Sandwich 180.50
            Subtotal 300.50
            GST 15.00
            Total 315.50
        """.trimIndent()

        val drafts = parseScreenshotDraftsLocally(text, now)

        assertEquals(2, drafts.size)
        assertAmount("120.00", drafts[0].amount)
        assertEquals("Coffee", drafts[0].comment)
        assertAmount("180.50", drafts[1].amount)
        assertEquals("Sandwich", drafts[1].comment)
        assertDate(2026, Calendar.AUGUST, 5, drafts[0].date)
    }

    @Test
    fun `local parser reads a payment screenshot as one paid record`() {
        val text = """
            Payment successful
            You paid
            ₹1,249.00
            to Amazon Pay
            05 Aug 2026, 3:42 PM
            Transaction ID: 123456789012
        """.trimIndent()

        val drafts = parseScreenshotDraftsLocally(text, now)

        assertEquals(1, drafts.size)
        assertAmount("1249.00", drafts[0].amount)
        assertEquals("Amazon Pay", drafts[0].comment)
        assertDate(2026, Calendar.AUGUST, 5, drafts[0].date)
    }

    @Test
    fun `local parser reads dated statement rows independently`() {
        val text = """
            05 Aug 2026 AMAZON 1,234.00
            06 Aug 2026 UBER 250.00
        """.trimIndent()

        val drafts = parseScreenshotDraftsLocally(text, now)

        assertEquals(2, drafts.size)
        assertAmount("1234.00", drafts[0].amount)
        assertEquals("AMAZON", drafts[0].comment)
        assertDate(2026, Calendar.AUGUST, 5, drafts[0].date)
        assertAmount("250.00", drafts[1].amount)
        assertEquals("UBER", drafts[1].comment)
        assertDate(2026, Calendar.AUGUST, 6, drafts[1].date)
    }

    @Test
    fun `local parser falls back to a visible total when there are no item lines`() {
        val text = """
            ABC Store
            Total ₹500
        """.trimIndent()

        val drafts = parseScreenshotDraftsLocally(text, now)

        assertEquals(1, drafts.size)
        assertAmount("500", drafts[0].amount)
        assertEquals("ABC Store", drafts[0].comment)
    }

    @Test
    fun `local parser ignores credited and refund lines`() {
        val text = """
            Paid ₹100
            Received ₹500
            Refund ₹50
        """.trimIndent()

        val drafts = parseScreenshotDraftsLocally(text, now)

        assertEquals(1, drafts.size)
        assertAmount("100", drafts[0].amount)
    }

    @Test
    fun `local parser ignores order numbers dates and quantities`() {
        val text = """
            Order No 1234567890
            05 Aug 2026
            2 x Coffee 50.00
        """.trimIndent()

        val drafts = parseScreenshotDraftsLocally(text, now)

        assertEquals(1, drafts.size)
        assertAmount("50.00", drafts[0].amount)
        assertEquals("Coffee", drafts[0].comment)
    }

    @Test
    fun `local parser pairs an amount-only line with the previous item label`() {
        val text = """
            Coffee
            50.00
        """.trimIndent()

        val drafts = parseScreenshotDraftsLocally(text, now)

        assertEquals(1, drafts.size)
        assertAmount("50.00", drafts[0].amount)
        assertEquals("Coffee", drafts[0].comment)
    }

    @Test
    fun `local parser keeps multiple payment rows on the same day`() {
        val text = """
            05 Aug 2026 Paid to Amazon ₹100
            05 Aug 2026 Paid to Uber ₹200
        """.trimIndent()

        val drafts = parseScreenshotDraftsLocally(text, now)

        assertEquals(2, drafts.size)
        assertAmount("100", drafts[0].amount)
        assertEquals("Amazon", drafts[0].comment)
        assertAmount("200", drafts[1].amount)
        assertEquals("Uber", drafts[1].comment)
    }

    @Test
    fun `local parser returns nothing when no amount is present`() {
        val drafts = parseScreenshotDraftsLocally("CAFE MOCHA\nThank you", now)
        assertTrue(drafts.isEmpty())
    }

    @Test
    fun `local parser ignores running balance and payment mode meta lines`() {
        val text = """
            Paid to BigBasket ₹850.00
            Payment mode: UPI
            Available balance ₹12,340.50
            Total items 2
        """.trimIndent()

        val drafts = parseScreenshotDraftsLocally(text, now)

        assertEquals(1, drafts.size)
        assertAmount("850.00", drafts[0].amount)
        assertEquals("BigBasket", drafts[0].comment)
    }

    @Test
    fun `local parser keeps balance due as the amount owed`() {
        val text = """
            Invoice INV-2026-0042
            Water purifier service
            Balance due ₹1,500
        """.trimIndent()

        val drafts = parseScreenshotDraftsLocally(text, now)

        assertEquals(1, drafts.size)
        assertAmount("1500", drafts[0].amount)
    }

    @Test
    fun `local parser handles currency words and spaced thousands`() {
        val text = """
            Restaurant bill
            Dinner Rs. 1 250.50
        """.trimIndent()

        val drafts = parseScreenshotDraftsLocally(text, now)

        assertEquals(1, drafts.size)
        assertAmount("1250.50", drafts[0].amount)
        assertEquals("Dinner", drafts[0].comment)
    }

    @Test
    fun `local parser keeps item rows when receipt also has a total`() {
        val text = """
            Corner Store
            01/09/2026
            Milk 60
            Bread 45
            Eggs 90
            Grand Total 195
            Cash 200
            Change 5
        """.trimIndent()

        val drafts = parseScreenshotDraftsLocally(text, now)

        assertEquals(3, drafts.size)
        assertAmount("60", drafts[0].amount)
        assertAmount("45", drafts[1].amount)
        assertAmount("90", drafts[2].amount)
        assertEquals("Milk", drafts[0].comment)
        assertDate(2026, Calendar.SEPTEMBER, 1, drafts[0].date)
    }

    @Test
    fun `local parser reads debits and ignores credits in a bank statement`() {
        val text = """
            05 Aug 2026 AMAZON 1,234.00 Dr
            05 Aug 2026 SALARY 50,000.00 Cr
            06 Aug 2026 UBER 250.00 Dr
        """.trimIndent()

        val drafts = parseScreenshotDraftsLocally(text, now)

        assertEquals(2, drafts.size)
        assertAmount("1234.00", drafts[0].amount)
        assertEquals("AMAZON", drafts[0].comment)
        assertAmount("250.00", drafts[1].amount)
        assertEquals("UBER", drafts[1].comment)
    }

    @Test
    fun `local parser ignores card numbers and reference ids as amounts`() {
        val text = """
            Card 4111 1111 1111 1111
            Txn ID 987654321012
            Coffee 120
        """.trimIndent()

        val drafts = parseScreenshotDraftsLocally(text, now)

        assertEquals(1, drafts.size)
        assertAmount("120", drafts[0].amount)
        assertEquals("Coffee", drafts[0].comment)
    }

    @Test
    fun `redaction hides cards phones emails upi accounts and ids but keeps amounts`() {
        val raw = """
            Card 4111 1111 1111 1111
            Phone +91 98765 43210
            Email john@example.com
            UPI john@okhdfcbank
            Account 123456789012
            Order No 987654321
            Amount ₹1,249.00
        """.trimIndent()

        val redacted = redactSensitiveText(raw)

        assertFalse(redacted.contains("4111 1111"))
        assertFalse(redacted.contains("98765 43210"))
        assertFalse(redacted.contains("john@example.com"))
        assertFalse(redacted.contains("john@okhdfcbank"))
        assertFalse(redacted.contains("123456789012"))
        assertFalse(redacted.contains("987654321"))
        assertTrue(redacted.contains("1,249.00"))
        assertTrue(redacted.contains("[card]"))
        assertTrue(redacted.contains("[phone]"))
        assertTrue(redacted.contains("[email]"))
        assertTrue(redacted.contains("[upi]"))
        assertTrue(redacted.contains("[account]"))
        assertTrue(redacted.contains("[id]"))
    }

    @Test
    fun `buildScreenshotSystemPrompt requests JSON array and redacted extraction rules`() {
        val prompt = buildScreenshotSystemPrompt()
        assertTrue(prompt.contains("JSON array"))
        assertTrue(prompt.contains("amount"))
        assertTrue(prompt.contains("comment"))
        assertTrue(prompt.contains("date"))
        assertTrue(prompt.contains("receipt") || prompt.contains("screenshot"))
        assertTrue(prompt.contains("Ignore totals"))
        assertTrue(prompt.contains("redacted"))
    }

    @Test
    fun `buildScreenshotUserPrompt includes redacted ocr text`() {
        val prompt = buildScreenshotUserPrompt("  Coffee 20\nLunch 150  ")
        assertTrue(prompt.startsWith("OCR text (redacted):\n"))
        assertTrue(prompt.contains("Coffee 20\nLunch 150"))
    }

    @Test
    fun indianGroupedBareAmountParses() {
        val drafts = parseScreenshotDraftsLocally("Paid 12,34,567.00", now)
        assertEquals(1, drafts.size)
        assertAmount("1234567.00", drafts[0].amount)
    }

    @Test
    fun identicalStatementRowsKept() {
        val drafts = parseScreenshotDraftsLocally("Coffee 50.00\nCoffee 50.00", now)
        assertEquals(2, drafts.size)
        assertTrue(drafts.all { it.comment == "Coffee" })
        drafts.forEach { assertAmount("50.00", it.amount) }
    }

    @Test
    fun ocrConfusablesFixed() {
        val drafts = parseScreenshotDraftsLocally("Coffee 12O.5O", now)
        assertEquals(1, drafts.size)
        assertAmount("120.50", drafts[0].amount)
        assertEquals("Coffee", drafts[0].comment)
    }

    @Test
    fun localDraftsNeedAiWeakAndStrong() {
        assertTrue(localDraftsNeedAi(emptyList()))
        assertTrue(
            localDraftsNeedAi(
                listOf(
                    ScreenshotSpendDraft(
                        amount = BigDecimal.TEN,
                        amountText = "10",
                        comment = "",
                        date = now,
                    )
                )
            )
        )
        assertFalse(
            localDraftsNeedAi(
                listOf(
                    ScreenshotSpendDraft(
                        amount = BigDecimal.TEN,
                        amountText = "10",
                        comment = "Coffee",
                        date = now,
                    )
                )
            )
        )
    }
}
