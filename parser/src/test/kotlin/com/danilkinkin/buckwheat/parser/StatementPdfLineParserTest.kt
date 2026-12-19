package com.danilkinkin.buckwheat.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

class StatementPdfLineParserTest {

    private fun assertAmount(expected: String, actual: BigDecimal) {
        assertEquals(0, BigDecimal(expected).compareTo(actual))
    }

    @Test
    fun debitLineWithBalance() {
        val result = StatementParser.parseTextLines(
            listOf("01/12/2026 Coffee Fifty 250.00 10,250.00"),
        )

        assertEquals(1, result.rows.size)
        assertEquals(MoneyDirection.SPENT, result.rows[0].type)
        assertAmount("250.00", result.rows[0].amount)
        assertEquals("Coffee Fifty", result.rows[0].comment)
        assertEquals(LocalDate.of(2026, 12, 1), result.rows[0].date.toLocalDate())
    }

    @Test
    fun creditMarkerMakesIncome() {
        val result = StatementParser.parseTextLines(
            listOf("02/12/2026 Salary Credited 50,000.00 60,250.00 Cr"),
        )

        assertEquals(1, result.rows.size)
        assertEquals(MoneyDirection.INCOME, result.rows[0].type)
        assertAmount("50000.00", result.rows[0].amount)
    }

    @Test
    fun signedAmountDecidesDirection() {
        val result = StatementParser.parseTextLines(
            listOf(
                "05 December 2026 Book Store -799.00",
                "2026-12-06 Interest Credited +125.50",
            ),
        )

        assertEquals(2, result.rows.size)
        assertEquals(MoneyDirection.SPENT, result.rows[0].type)
        assertAmount("799.00", result.rows[0].amount)
        assertEquals(MoneyDirection.INCOME, result.rows[1].type)
        assertAmount("125.50", result.rows[1].amount)
    }

    @Test
    fun headersAndBalanceLinesSkipped() {
        val result = StatementParser.parseTextLines(
            listOf(
                "Date Description Debit Credit Balance",
                "Opening Balance 10,500.00",
                "01/12/2026 Coffee Fifty 250.00 10,250.00",
                "Page 1 of 3",
            ),
        )

        assertEquals(1, result.rows.size)
        assertEquals("Coffee Fifty", result.rows[0].comment)
    }

    @Test
    fun creditWordMakesUnsignedAmountIncome() {
        // Our own period-report PDFs print income amounts unsigned without a Cr marker;
        // the description word must still route them to INCOME, not SPENT.
        val result = StatementParser.parseTextLines(
            listOf("2026-12-02 | Salary Credited | [Cash]  50000.00"),
        )

        assertEquals(1, result.rows.size)
        assertEquals(MoneyDirection.INCOME, result.rows[0].type)
        assertAmount("50000.00", result.rows[0].amount)
    }

    @Test
    fun secondDateStrippedFromDescription() {
        val result = StatementParser.parseTextLines(
            listOf("03/12/2026 04/12/2026 Groceries Mart 1,500.00"),
        )

        assertEquals(1, result.rows.size)
        assertTrue(result.rows[0].comment.contains("Groceries Mart"))
        assertAmount("1500.00", result.rows[0].amount)
    }

    // :parser has no dependency on :app utilities; keep the conversion local.
    private fun Date.toLocalDate(): LocalDate =
        toInstant().atZone(ZoneId.systemDefault()).toLocalDate()
}
