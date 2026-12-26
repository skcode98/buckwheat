package com.danilkinkin.buckwheat.analytics.report

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Test

class MonthlyPeriodReportTest {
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
