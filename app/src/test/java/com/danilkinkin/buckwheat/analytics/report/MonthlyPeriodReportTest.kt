package com.danilkinkin.buckwheat.analytics.report

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Test

class MonthlyPeriodReportTest {
    @Test
    fun totalsAndChartUseTheSameInclusiveCalendarDays() {
        val day = java.time.LocalDate.of(2026, 12, 31)
        fun date(offset: Long, hour: Int = 0) = Date.from(
            day.plusDays(offset).atTime(hour, 0).atZone(java.time.ZoneId.systemDefault()).toInstant(),
        )
        val row = Transaction(TransactionType.SPENT, BigDecimal.TEN, date(0, 23))
        val rows = listOf(
            row, row.copy(date = date(-1)), row.copy(date = date(1), type = TransactionType.INCOME),
            row.copy(isDeleted = true),
        )
        assertEquals(listOf(row), currentReportRows(rows, "", null, date(0), date(0)))
        val report = periodReport(rows, BigDecimal("50"), date(0), date(0))
        assertEquals(BigDecimal.TEN, report.spent)
        assertEquals(report.spent, report.timeline.single())
        assertEquals(report.spent, report.categories.single().total)
        assertEquals(BigDecimal.ZERO, report.income)
    }

    @Test
    fun currentReportUsesBudgetAccountsIncludingLegacyDefault() {
        val legacy = Transaction(TransactionType.SPENT, BigDecimal.TEN, Date(0))
        val income = legacy.copy(type = TransactionType.INCOME, accountId = 9L)
        val rows = listOf(legacy, income, legacy.copy(accountId = 17L))
        assertEquals(listOf(legacy, income), currentReportRows(rows, "9", 9L))
        assertEquals(rows, currentReportRows(rows, "", 9L))
    }

    @Test
    fun spendingAndIncomeExcludeTransfersAndBudgetMarkers() {
        val date = Date(0)
        val tea = Transaction(TransactionType.SPENT, BigDecimal.TEN, date, category = "Tea")
        val rows = listOf(
            tea, tea.copy(value = BigDecimal(100), category = "Food"),
            tea.copy(type = TransactionType.TRANSFER),
            tea.copy(type = TransactionType.INCOME, isBudgetMarker = true),
            tea.copy(type = TransactionType.INCOME, value = BigDecimal(200)),
        )
        val report = periodReport(rows, BigDecimal.ZERO, date, date)
        assertEquals(BigDecimal(110), report.spent)
        assertEquals(BigDecimal(200), report.income)
        assertEquals(listOf("Food", "Tea"), report.categories.map { it.name })
    }

    @Test
    fun printPaginationIncludesSummaryEvenWithoutCategoryBreakdown() {
        val report = periodReport(emptyList(), BigDecimal.ZERO, null, null)
        fun pages(count: Int) = PdfReportWriter.pageCount(
            report.copy(categories = List(count) { ReportCategory("Item $it", BigDecimal.ONE) }),
        )
        assertEquals(1, pages(0))
        assertEquals(1, pages(15))
        assertEquals(2, pages(16))
        assertEquals(2, pages(30))
    }
}
