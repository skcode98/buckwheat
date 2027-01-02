package com.danilkinkin.buckwheat.statementimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class StatementImportAssistTest {
    @Test
    fun `matches debit credit template with aliases and keeps unmatched headers`() {
        val match = CsvImportTemplates.match(
            listOf("Txn Date", "Narration", "Withdrawal", "Deposit", "Closing Balance", "Branch"),
        )
        assertNotNull(match)
        assertEquals("debit_credit", match!!.templateName)
        assertEquals(0, match.mapping.dateIndex)
        assertEquals(1, match.mapping.descriptionIndex)
        assertEquals(2, match.mapping.debitIndex)
        assertEquals(3, match.mapping.creditIndex)
        assertEquals(4, match.mapping.balanceIndex)
        assertEquals(listOf("Branch"), match.unmatchedHeaders)
        assertTrue(match.confidence > 0.9)
    }

    @Test
    fun `signed amount template detected and unknown headers fail`() {
        val match = CsvImportTemplates.match(listOf("Posted Date", "Details", "Amount", "Type"))
        assertNotNull(match)
        assertEquals(2, match!!.mapping.amountIndex)
        assertTrue(match.mapping.descriptionIndex >= 0)
        assertNull(CsvImportTemplates.match(listOf("foo", "bar", "baz")))
    }

    private fun row(
        i: Int,
        date: String,
        signed: String,
        currency: String = "INR",
        reference: String = "",
        debt: Boolean = false,
    ) = TransferPairingRow(i, LocalDate.parse(date), BigDecimal(signed), currency, "acc", reference, debt)

    @Test
    fun `pairs equal opposite amounts within window and prefers matching reference`() {
        val result = TransferPairing.suggest(
            listOf(
                row(0, "2026-06-01", "-500", reference = "to savings"),
                row(1, "2026-06-02", "500", reference = "from salary"),
                row(2, "2026-06-01", "-500", reference = "same"),
                row(3, "2026-06-02", "500", reference = "same"),
            ),
        )
        assertTrue(result.ambiguousRowIndexes.isNotEmpty())
        val clean = TransferPairing.suggest(
            listOf(
                row(0, "2026-06-01", "-500", reference = "xfer"),
                row(1, "2026-06-04", "500", reference = "xfer"),
            ),
        )
        assertEquals(1, clean.suggestions.size)
        assertTrue(clean.suggestions.single().sameReference)
        assertEquals(3L, clean.suggestions.single().dateDistanceDays)
        assertTrue(clean.ambiguousRowIndexes.isEmpty())
    }

    @Test
    fun `does not pair outside window different currency debt-linked or mismatched amounts`() {
        val rows = listOf(
            row(0, "2026-06-01", "-500"),
            row(1, "2026-06-05", "500"),
            row(2, "2026-06-01", "-500", currency = "USD"),
            row(3, "2026-06-01", "500", currency = "USD", debt = true),
            row(4, "2026-06-01", "-400"),
        )
        val result = TransferPairing.suggest(rows)
        assertTrue(result.suggestions.isEmpty())
        assertTrue(result.ambiguousRowIndexes.isEmpty())
    }

    @Test
    fun `report counts issues and validates row indexes`() {
        val issues = ImportIssueReport.build(
            totalRows = 5,
            invalidDates = 1,
            invalidAmounts = 2,
            skipped = 1,
            excludedRowIndexes = setOf(2, 4),
            ambiguousRowIndexes = setOf(0),
            duplicateRowIndexes = setOf(1, 9),
        )
        assertEquals(6, issues.size)
        val excluded = issues.first { it.code == ImportIssueCode.EXCLUDED_BY_USER }
        assertEquals(listOf(2, 4), excluded.rowIndexes)
        val duplicates = issues.first { it.code == ImportIssueCode.DUPLICATE_CANDIDATE }
        assertEquals(listOf(1), duplicates.rowIndexes)
        assertEquals(3, ImportIssueReport.validRowCount(5, setOf(2, 4)))
    }
}
