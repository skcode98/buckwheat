package com.danilkinkin.buckwheat.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

// Closing balance is the anchor signal for balance-ledger imports: the last running
// balance in a table, or an explicit closing-balance footer line. Rows are unaffected.
class StatementClosingBalanceTest {

    private fun assertAmount(expected: String, actual: BigDecimal?) {
        assertEquals(0, BigDecimal(expected).compareTo(actual ?: BigDecimal.ZERO))
    }

    @Test
    fun tableBalanceColumnExposesLastBalance() {
        val csv = """
            Date,Narration,Debit,Credit,Balance
            12/01/2026,COFFEE SHOP,250.00,,9750.00
            13/01/2026,SALARY,,50000.00,59750.00
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(2, result.rows.size)
        assertAmount("59750.00", result.closingBalance)
    }

    @Test
    fun tableWithoutBalanceColumnHasNoClosingBalance() {
        val csv = """
            Date,Description,Amount
            2026-01-12,GROCERIES,-1234.50
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(1, result.rows.size)
        assertNull(result.closingBalance)
    }

    @Test
    fun footerRowWithoutDateStillSetsClosingBalance() {
        val csv = """
            Date,Description,Amount,Balance
            2026-01-12,GROCERIES,-1234.50,8765.50
            ,Closing Balance,,8765.50
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(1, result.rows.size)
        assertAmount("8765.50", result.closingBalance)
    }

    @Test
    fun textLinesClosingBalanceFooterIsCaptured() {
        val lines = listOf(
            "12/01/2026 COFFEE SHOP 250.00 9750.00",
            "13/01/2026 SALARY 50000.00 59750.00",
            "Closing Balance 59,750.00",
        )

        val result = StatementParser.parseTextLines(lines)

        assertEquals(2, result.rows.size)
        assertAmount("59750.00", result.closingBalance)
    }

    @Test
    fun textLinesOpeningBalanceIsNotAClosingBalance() {
        val lines = listOf(
            "Opening Balance 10,000.00",
            "12/01/2026 COFFEE SHOP 250.00 9750.00",
        )

        val result = StatementParser.parseTextLines(lines)

        assertEquals(1, result.rows.size)
        assertNull(result.closingBalance)
    }
}
