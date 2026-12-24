package com.danilkinkin.buckwheat.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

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
        assertEquals(MoneyDirection.SPENT, result.rows[0].type)
        assertAmount("250.00", result.rows[0].amount)
        assertEquals("COFFEE SHOP", result.rows[0].comment)
        assertEquals(LocalDate.of(2026, 1, 12), result.rows[0].date.toLocalDate())
        assertEquals(MoneyDirection.INCOME, result.rows[1].type)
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
        assertEquals(MoneyDirection.SPENT, result.rows[0].type)
        assertAmount("1234.50", result.rows[0].amount)
        assertEquals(MoneyDirection.INCOME, result.rows[1].type)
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
        assertEquals(MoneyDirection.SPENT, result.rows[0].type)
        assertAmount("500.00", result.rows[0].amount)
        assertEquals(MoneyDirection.INCOME, result.rows[1].type)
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
        assertEquals(MoneyDirection.SPENT, result.rows[0].type)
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
    fun slashDateOrderFollowsFileEvidence() {
        // A day > 12 in either slot proves the file's order; the ambiguous case
        // resolves by the caller's decision instead of a fixed pattern order.
        assertEquals(
            LocalDate.of(2025, 4, 13),
            StatementParser.parseStatementDate("13/04/2025", dayFirst = true)?.toLocalDate(),
        )
        assertEquals(
            LocalDate.of(2025, 3, 13),
            StatementParser.parseStatementDate("03/13/2025", dayFirst = false)?.toLocalDate(),
        )
        assertEquals(
            LocalDate.of(2025, 4, 3),
            StatementParser.parseStatementDate("03/04/2025", dayFirst = true)?.toLocalDate(),
        )
        assertEquals(
            LocalDate.of(2025, 3, 4),
            StatementParser.parseStatementDate("03/04/2025", dayFirst = false)?.toLocalDate(),
        )
    }

    @Test
    fun slashDateOrderDetectionReadsEvidenceFromSamples() {
        assertEquals(true, detectSlashDateDayFirst(sequenceOf("13/01/2026 GOODS")))
        assertEquals(false, detectSlashDateDayFirst(sequenceOf("01/13/2026 GOODS")))
        assertNull(detectSlashDateDayFirst(sequenceOf("03/04/2025", "05/06/2025")))
    }

    @Test
    fun parseCsvDisambiguatesMonthFirstFiles() {
        // 13 in the second slot can only be a US-style month-first file.
        val csv = """
            Date,Description,Amount
            03/13/2025,US GROCERIES,-10.00
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(1, result.rows.size)
        assertEquals(LocalDate.of(2025, 3, 13), result.rows[0].date.toLocalDate())
    }

    @Test
    fun statementAmountToleratesCurrencyAndGrouping() {
        assertAmount("-1234.56", StatementParser.parseStatementAmount("₹1,234.56")!!.let { -it })
        assertAmount("2500.00", StatementParser.parseStatementAmount("Rs. 2,500.00")!!)
        assertAmount("-500.00", StatementParser.parseStatementAmount("(500.00)")!!)
        assertAmount("500.00", StatementParser.parseStatementAmount("500.00 DR")!!.let { it })
    }

    @Test
    fun trailingDrCrInAmountCellDecidesDirection() {
        // Single unsigned Amount column with the direction written in the cell: the
        // parser used to strip the marker and call every positive amount INCOME.
        val csv = """
            Date,Description,Amount
            12/01/2026,UPI PAYMENT,"1,250.00 Dr"
            13/01/2026,SALARY CREDIT,"50,000.00 Cr"
            14/01/2026,TRAILING MINUS,"250.00-"
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(3, result.rows.size)
        assertEquals(MoneyDirection.SPENT, result.rows[0].type)
        assertAmount("1250.00", result.rows[0].amount)
        assertEquals(MoneyDirection.INCOME, result.rows[1].type)
        assertAmount("50000.00", result.rows[1].amount)
        assertEquals(MoneyDirection.SPENT, result.rows[2].type)
        assertAmount("250.00", result.rows[2].amount)
    }

    @Test
    fun hyphenatedMonthDatesParse() {
        val csv = """
            Date,Description,Debit
            01-Dec-2026,COFFEE,250.00
            02-DEC-26,SALARY DEBIT SIDE,100.00
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(2, result.rows.size)
        assertEquals(LocalDate.of(2026, 12, 1), result.rows[0].date.toLocalDate())
        assertEquals(LocalDate.of(2026, 12, 2), result.rows[1].date.toLocalDate())
    }

    @Test
    fun hdfcStyleHeadersWithSuffixes() {
        // "Debit Amount (INR)" normalizes to debitamountinr: the old exact-set matching
        // missed it entirely; contains-based detection must map it to Debit.
        val csv = """
            Date,Description,Chq/Ref Number,Debit Amount (INR),Credit Amount (INR),Balance (INR)
            01/12/2026,COFFEE SHOP,REF1,250.00,,9750.00
            02/12/2026,SALARY,REF2,,50000.00,59750.00
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(2, result.rows.size)
        assertEquals(MoneyDirection.SPENT, result.rows[0].type)
        assertAmount("250.00", result.rows[0].amount)
        assertEquals(MoneyDirection.INCOME, result.rows[1].type)
        assertAmount("50000.00", result.rows[1].amount)
    }

    @Test
    fun iciciStyleHeadersPreferTransactionDate() {
        val csv = """
            Srl No,Value Date,Transaction Date,Cheque Number,Transaction Remarks,Withdrawal Amount,Deposit Amount,Balance
            1,01/12/2026,02/12/2026,,UPI PAYMENT,499.00,,9501.00
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(1, result.rows.size)
        assertEquals(LocalDate.of(2026, 12, 2), result.rows[0].date.toLocalDate())
        assertEquals("UPI PAYMENT", result.rows[0].comment)
        assertEquals(MoneyDirection.SPENT, result.rows[0].type)
    }

    @Test
    fun preambleLinesAndRepeatedHeadersAreTolerated() {
        val csv = """
            HDFC BANK LTD - ACCOUNT STATEMENT
            Account No: 50100XXXXX1234
            Date,Description,Debit,Credit,Balance
            01/11/2026,NOV COFFEE,250.00,,9750.00
            Date,Description,Debit,Credit,Balance
            01/12/2026,DEC COFFEE,300.00,,9450.00
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(2, result.rows.size)
        assertEquals(0, result.skipped)
        assertEquals("NOV COFFEE", result.rows[0].comment)
        assertEquals(LocalDate.of(2026, 11, 1), result.rows[0].date.toLocalDate())
        assertEquals(LocalDate.of(2026, 12, 1), result.rows[1].date.toLocalDate())
    }

    @Test
    fun manualMappingOverridesDetection() {
        // Headers auto-detect would misread (no known names); the user-mapped indexes
        // (as chosen in the Advanced UI) must drive the parse instead.
        val table = StatementParser.splitCsv(
            """
            day,what did i do,how much
            2026-12-01,COFFEE,250.00
            """.trimIndent(),
        )
        val detected = StatementParser.detectColumns(table)
        assertTrue(!detected.isUsable) // nothing usable detected

        val mapping = ColumnMapping(
            headerRowIndex = 0,
            dateIndex = 0,
            descriptionIndex = 1,
            amountIndex = 2,
        )
        val result = StatementParser.parseTable(table, mapping)

        assertEquals(1, result.rows.size)
        assertEquals("COFFEE", result.rows[0].comment)
        assertAmount("250.00", result.rows[0].amount)
        assertEquals(LocalDate.of(2026, 12, 1), result.rows[0].date.toLocalDate())
        // Unsigned single Amount with no type marker routes positive to INCOME by the
        // signed convention; direction comes from the mapping/signs in real files.
        assertEquals(MoneyDirection.INCOME, result.rows[0].type)
    }

    @Test
    fun semicolonDelimitedEuropeanCsvIsParsed() {
        val csv = """
            Date;Description;Amount
            01/12/2026;COFFEE;-250,00
            02/12/2026;SALARY;50000,00
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(2, result.rows.size)
        assertEquals(MoneyDirection.SPENT, result.rows[0].type)
        assertAmount("250.00", result.rows[0].amount)
        assertEquals(MoneyDirection.INCOME, result.rows[1].type)
        assertAmount("50000.00", result.rows[1].amount)
    }

    @Test
    fun tabDelimitedCsvIsParsed() {
        val csv = "Date\tDescription\tAmount\n" +
            "01/12/2026\tCOFFEE\t-250.00\n" +
            "02/12/2026\tSALARY\t50000.00"

        val result = StatementParser.parseCsv(csv)

        assertEquals(2, result.rows.size)
        assertEquals(MoneyDirection.SPENT, result.rows[0].type)
        assertAmount("250.00", result.rows[0].amount)
        assertEquals(MoneyDirection.INCOME, result.rows[1].type)
        assertAmount("50000.00", result.rows[1].amount)
    }

    @Test
    fun quotedCommasDoNotHijackSemicolonSniff() {
        // Quoted descriptions carry more commas than the file carries semicolons;
        // quote-blind counting used to sniff this as comma-delimited and lose rows.
        val csv = """
            Date;Description;Amount
            01/12/2026;"SHOP, MAIN, STREET, CITY";-250,00
            02/12/2026;"CAFE, CENTRAL, ROAD, TOWN";-100,00
            03/12/2026;SALARY;50000,00
        """.trimIndent()

        val result = StatementParser.parseCsv(csv)

        assertEquals(3, result.rows.size)
        assertEquals("SHOP, MAIN, STREET, CITY", result.rows[0].comment)
        assertEquals(MoneyDirection.SPENT, result.rows[0].type)
        assertAmount("250.00", result.rows[0].amount)
        assertEquals(MoneyDirection.INCOME, result.rows[2].type)
        assertAmount("50000.00", result.rows[2].amount)
    }

    @Test
    fun headerRowPickerCanMapWhenHeaderNotFirst() {
        val table = StatementParser.splitCsv(
            """
            Bank export nonsense
            garbage,row,here
            Date,Description,Amount
            2026-12-01,COFFEE,-250.00
            """.trimIndent(),
        )

        val candidates = StatementParser.headerRowCandidates(table)
        assertTrue(candidates.contains(2))
        val mapping = StatementParser.mappingForHeaderRow(table, 2)
        val result = StatementParser.parseTable(table, mapping)

        assertEquals(1, result.rows.size)
        assertEquals("COFFEE", result.rows[0].comment)
        assertEquals(MoneyDirection.SPENT, result.rows[0].type)
    }

    @Test
    fun excel1904SerialUses1904Epoch() {
        val parsed = StatementParser.parseStatementDate("45000", excel1904 = true)!!
        val local = parsed.toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        assertEquals(java.time.LocalDate.of(1904, 1, 1).plusDays(45000), local)

        val parsed1900 = StatementParser.parseStatementDate("45000", excel1904 = false)!!
        val local1900 = parsed1900.toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        assertEquals(java.time.LocalDate.of(1899, 12, 30).plusDays(45000), local1900)
    }

    // :parser has no dependency on :app utilities; keep the conversion local.
    private fun Date.toLocalDate(): LocalDate =
        toInstant().atZone(ZoneId.systemDefault()).toLocalDate()
}
