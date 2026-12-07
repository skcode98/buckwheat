package com.danilkinkin.buckwheat.statementimport

import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toLocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class StatementParserTest {

    private fun assertAmount(expected: String, actual: BigDecimal) {
        assertEquals(0, BigDecimal(expected).compareTo(actual))
    }

    @Test
    fun debitCreditColumnsRouteByColumn() {
        val csv = """
            Date,Narration,Debit,Credit,Balance
            12/01/2026,COFFEE SHOP,250.00,,9750.00
            13/01/2026,SALARY,,50000.00,59750.00
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(2, result.rows.size)
        assertEquals(0, result.skipped)
        assertEquals(TransactionType.SPENT, result.rows[0].type)
        assertAmount("250.00", result.rows[0].amount)
        assertEquals("COFFEE SHOP", result.rows[0].comment)
        assertEquals(LocalDate.of(2026, 1, 12), result.rows[0].date.toLocalDate())
        assertEquals(TransactionType.INCOME, result.rows[1].type)
        assertAmount("50000.00", result.rows[1].amount)
    }

    @Test
    fun signedAmountColumnRoutesBySign() {
        val csv = """
            Date,Description,Amount
            2026-01-12,GROCERIES,"-1,234.50"
            2026-01-13,REFUND,75.25
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(2, result.rows.size)
        assertEquals(TransactionType.SPENT, result.rows[0].type)
        assertAmount("1234.50", result.rows[0].amount)
        assertEquals(TransactionType.INCOME, result.rows[1].type)
        assertAmount("75.25", result.rows[1].amount)
    }

    @Test
    fun drCrTypeColumnRoutesByMarker() {
        val csv = """
            Date,Particulars,Type,Amount
            12 Jan 2026,ATM WITHDRAWAL,DR,500.00
            13 Jan 2026,INTEREST,CR,42.50
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(2, result.rows.size)
        assertEquals(TransactionType.SPENT, result.rows[0].type)
        assertAmount("500.00", result.rows[0].amount)
        assertEquals(TransactionType.INCOME, result.rows[1].type)
        assertAmount("42.50", result.rows[1].amount)
        assertEquals(LocalDate.of(2026, 1, 12), result.rows[0].date.toLocalDate())
    }

    @Test
    fun accountingParenthesesAreSpent() {
        val csv = """
            Value Date,Description,Amount
            2026-01-12,UTILITIES,(899.00)
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(1, result.rows.size)
        assertEquals(TransactionType.SPENT, result.rows[0].type)
        assertAmount("899.00", result.rows[0].amount)
    }

    @Test
    fun zeroAndUnparseableRowsAreSkipped() {
        val csv = """
            Date,Description,Debit,Credit
            not-a-date,BROKEN,10.00,
            12/01/2026,ZERO ROW,0.00,0.00
            12/01/2026,OK ROW,10.00,
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(1, result.rows.size)
        assertEquals(2, result.skipped)
        assertEquals("OK ROW", result.rows[0].comment)
    }

    @Test
    fun quotedCsvCellsKeepCommas() {
        val csv = "Date,Description,Debit\n12/01/2026,\"SHOP, MAIN ST\",99.00"

        val result = StatementParser.parseCsv(csv)

        assertEquals(1, result.rows.size)
        assertEquals("SHOP, MAIN ST", result.rows[0].comment)
        assertAmount("99.00", result.rows[0].amount)
    }

    @Test
    fun unrecognizedHeaderYieldsNoRows() {
        val result = StatementParser.parseCsv("foo,bar\n1,2")

        assertTrue(result.rows.isEmpty())
    }

    @Test
    fun excelSerialDateConverts() {
        val date = StatementParser.parseStatementDate("45658")

        assertEquals(LocalDate.of(2025, 1, 1), date?.toLocalDate())
    }

    @Test
    fun statementAmountToleratesCurrencyAndGrouping() {
        assertAmount("-1234.56", StatementParser.parseStatementAmount("₹1,234.56")!!.let { -it })
        assertAmount("2500.00", StatementParser.parseStatementAmount("Rs. 2,500.00")!!)
        assertAmount("-500.00", StatementParser.parseStatementAmount("(500.00)")!!)
        assertAmount("500.00", StatementParser.parseStatementAmount("500.00 DR")!!.let { it })
    }
}
