package com.danilkinkin.buckwheat.statementimport

import com.danilkinkin.buckwheat.parser.*
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

class AdvancedImportTest {
    @Test fun newestFirstStatementUsesLatestBalanceAndIgnoresOpeningRow() {
        val parsed = StatementParser.parseCsv(
            "Date,Description,Amount,Balance\n2026-04-06,Tea,-25,75\n2026-04-05,Pay,100,100\n,Opening balance,,0"
        )
        assertEquals("75", parsed.closingBalance?.toPlainString())
    }

    @Test fun rejectMergedPricesAndConflictingDirections() {
        assertNull(StatementParser.parseStatementAmount("50.00 200"))
        assertNull(StatementParser.parseStatementAmount("10abc20"))
        val rows = listOf(listOf("Date", "Debit", "Credit", "Type"),
            listOf("2026-04-03", "50", "25", "Dr"),
            listOf("2026-04-04", "50", "", "Cr"),
            listOf("2026-04-05", "0", "75", "Cr"))
        val parsed = StatementParser.parseTable(rows)
        assertEquals(2, parsed.skipped)
        assertEquals("75", parsed.rows.single().amount.stripTrailingZeros().toPlainString())
    }

    @Test fun pdfColumnsMatchCsvWithRepeatedHeadingAndBlankDebitOrCredit() {
        fun row(vararg fields: Pair<Int, String>) = fields.map { (x, text) -> PdfColumn(text, x) }
        val header = row(100 to "Date", 300 to "Description", 500 to "Debit", 700 to "Credit", 900 to "Balance")
        val pdf = alignPdfColumns(listOf(
            header,
            row(100 to "03/04/2026", 270 to "Tea", 320 to "House", 530 to "25", 910 to "975"),
            header,
            row(100 to "04/04/2026", 300 to "Salary", 720 to "800", 910 to "1775"),
        ))
        val csv = StatementParser.splitCsv(
            "Date,Description,Debit,Credit,Balance\n03/04/2026,Tea House,25,,975\n04/04/2026,Salary,,800,1775"
        )
        val mapping = StatementParser.detectColumns(pdf).copy(dateOrder = StatementDateOrder.DMY)
        assertEquals(StatementParser.parseTable(csv, mapping), StatementParser.parseTable(pdf, mapping))
        assertEquals(listOf(MoneyDirection.SPENT, MoneyDirection.INCOME),
            StatementParser.parseTable(pdf, mapping).rows.map { it.type })
    }

    @Test fun utf16ExcelExportAndPositiveExpenses() {
        val text = "Date\tDescription\tAmount\n2026-04-03\tCoffee\t35"
        val table = StatementParser.splitCsv(statementText(text.toByteArray(Charsets.UTF_16)))
        val mapping = StatementParser.detectColumns(table).copy(positiveIsExpense = true)
        assertEquals(MoneyDirection.SPENT, StatementParser.parseTable(table, mapping).rows.single().type)
    }

    @Test fun ambiguousDebitAndCreditCannotBecomeOnePayment() {
        val table = listOf(listOf("Date", "Debit", "Credit"), listOf("2026-04-03", "50", "25"))
        assertEquals(1, StatementParser.parseTable(table).skipped)
    }

    @Test fun excelDateTimePreservesTimeAndDateSystem() {
        val table = listOf(listOf("Date", "Debit"), listOf("45658.5", "35"))
        val mapping = StatementParser.detectColumns(table)
        val first = StatementParser.parseTable(table, mapping).rows.single().date.toInstant().atZone(ZoneId.systemDefault())
        val second = StatementParser.parseTable(table, mapping, true).rows.single().date.toInstant().atZone(ZoneId.systemDefault())
        assertEquals(12, first.hour)
        assertEquals(first.plusDays(1462), second)
    }
    @Test fun headerlessFirstRowAndExplicitDateOrder() {
        val data = listOf(listOf("03/04/2026", "Coffee", "5.00", "SPENT"))
        val fields = ColumnMapping(dateIndex = 0, descriptionIndex = 1, amountIndex = 2, typeIndex = 3)
        for ((format, month) in listOf(StatementDateOrder.DMY to 4, StatementDateOrder.MDY to 3)) {
            val row = StatementParser.parseTable(data, fields.copy(dateOrder = format)).rows.single()
            assertEquals(month, row.date.toInstant().atZone(ZoneId.systemDefault()).monthValue)
            assertEquals(MoneyDirection.SPENT, row.type)
        }
    }

    @Test fun ambiguousColumnsAndInvalidCalendarDatesAreRejected() {
        val fields = ColumnMapping(dateIndex = 0, debitIndex = 1, creditIndex = 1)
        assertFalse(fields.isUsable)
        assertTrue(StatementParser.parseTable(listOf(listOf("31/02/2026", "20")),
            fields.copy(creditIndex = -1, dateOrder = StatementDateOrder.DMY)).rows.isEmpty())
    }

    @Test fun onlyValidLocalColumnSuggestionsAreAccepted() {
        assertNull(suggestedColumns("0,1,3,-1,-1,-1,-1", 3, ColumnMapping()))
        assertNull(suggestedColumns("0,1,1,-1,-1,-1,-1", 3, ColumnMapping()))
        assertEquals(2, suggestedColumns("0,1,2,-1,-1,-1,-1", 3, ColumnMapping())?.amountIndex)
    }
}
