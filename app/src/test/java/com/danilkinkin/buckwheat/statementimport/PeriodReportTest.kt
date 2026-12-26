package com.danilkinkin.buckwheat.statementimport

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.settings.buildPeriodSummary
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class PeriodReportTest {
    @Test
    fun printingOnlyTheSecondPageExcludesFirstPageRows() {
        val sample = sampleReport()
        val report = sample.copy(transactions = List(70) {
            sample.transactions.first().copy(comment = "payment-$it-end")
        })
        assertEquals(2, PeriodPdfReport.pageCount(report))
        val pdf = PeriodPdfReport.buildPeriodPdf(report) { it == 1 }.toString(Charsets.ISO_8859_1)
        assertTrue("payment-69-end" in pdf)
        assertTrue("payment-0-end" !in pdf)
        assertTrue("/Count 1" in pdf)
    }


    private fun sampleReport(): PeriodReportData {
        val spends = listOf(
            Transaction(
                type = TransactionType.SPENT,
                value = BigDecimal("100.00"),
                date = LocalDate.of(2026, 1, 3).toDate(),
                comment = "Groceries (weekly)",
                category = "Food",
                accountId = 7L,
            ),
            Transaction(
                type = TransactionType.SPENT,
                value = BigDecimal("50.00"),
                date = LocalDate.of(2026, 1, 4).toDate(),
                comment = "Bus pass",
                category = "Transport",
            ),
            Transaction(
                type = TransactionType.INCOME,
                value = BigDecimal("1000.00"),
                date = LocalDate.of(2026, 1, 5).toDate(),
                comment = "Salary",
            ),
        )
        val summary = buildPeriodSummary(
            startDate = LocalDate.of(2026, 1, 1).toDate(),
            finishDate = LocalDate.of(2026, 1, 31).toDate(),
            actualFinishDate = null,
            budget = BigDecimal("2000.00"),
            spends = spends,
        )
        return buildPeriodReportData(
            title = "Buckwheat period report",
            summary = summary,
            spends = spends,
            accountNames = mapOf(7L to "Bank"),
            currencyCode = "INR",
        )
    }

    @Test
    fun totalsSplitSpentAndIncome() {
        val report = sampleReport()

        assertEquals(0, BigDecimal("150.00").compareTo(report.totalSpent))
        assertEquals(0, BigDecimal("1000.00").compareTo(report.totalIncome))
        assertEquals(3, report.transactions.size)
        assertEquals("Bank", report.transactions[0].accountName)
        assertEquals("Food", report.transactions[0].categoryName)
    }

    @Test
    fun pdfHasHeaderFooterAndEscapedText() {
        val pdf = PeriodPdfReport.buildPeriodPdf(sampleReport())
            .toString(Charsets.ISO_8859_1)

        assertTrue(pdf.startsWith("%PDF-1.4"))
        assertTrue(pdf.contains("%%EOF"))
        assertTrue(pdf.contains("Total spent: 150.00"))
        // Parentheses in comments are escaped inside PDF literal strings.
        assertTrue(pdf.contains("Groceries \\(weekly\\)"))
    }

    @Test
    fun xlsxReportContainsTotals() {
        val table = XlsxReader.read(XlsxWriter.buildPeriodXlsx(sampleReport()))

        val flat = table.flatten()
        assertTrue("Buckwheat period report" in flat)
        assertTrue("150.00" in flat)
        assertTrue("1000.00" in flat)
    }

    @Test
    fun sanitizeMapsCurrencyGlyphs() {
        assertEquals("Rs.100 EUR 5 GBP 2 - x\ty", PeriodPdfReport.sanitize("₹100 €5 £2 · x\ty"))
    }
}
