package com.danilkinkin.buckwheat.ai

import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toDate
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MonthReportScopingTest {
    private fun date(year: Int, month: Int, day: Int): Date =
        LocalDate.of(year, month, day).toDate()

    private fun spent(day: Int, value: String, accountId: Long? = null): Transaction =
        Transaction(
            type = TransactionType.SPENT,
            value = BigDecimal(value),
            date = date(2026, 12, day),
            accountId = accountId,
        )

    private fun period(
        id: Int,
        start: LocalDate,
        finish: LocalDate = start.plusDays(29),
        imported: Boolean = false,
        periodType: String = "MONTHLY",
    ): BudgetPeriod = BudgetPeriod(
        budget = BigDecimal("1000"),
        startDate = start.toDate(),
        finishDate = finish.toDate(),
        actualFinishDate = null,
        currencyCode = "INR",
        totalSpent = BigDecimal.ZERO,
        isImported = imported,
        periodType = periodType,
    ).also { it.id = id }

    // --- periodTransactions ---

    @Test
    fun `period window keeps rows inside it and drops the rest`() {
        val rows = listOf(spent(1, "10"), spent(15, "20"), spent(31, "30"))

        val scoped = periodTransactions(rows, date(2026, 12, 1), date(2026, 12, 31))

        assertEquals(listOf(rows[0], rows[1], rows[2]), scoped)
    }

    @Test
    fun `period window is inclusive on both boundary days`() {
        val rows = listOf(spent(5, "10"), spent(6, "20"), spent(7, "30"))

        val scoped = periodTransactions(rows, date(2026, 12, 5), date(2026, 12, 7))

        assertEquals(3, scoped.size)
    }

    @Test
    fun `period window drops rows before start and after finish`() {
        val rows = listOf(spent(4, "10"), spent(8, "20"))

        val scoped = periodTransactions(rows, date(2026, 12, 5), date(2026, 12, 7))

        assertTrue(scoped.isEmpty())
    }

    // --- filterByAccountScope ---

    @Test
    fun `empty account scope keeps every row`() {
        val rows = listOf(spent(1, "10", 1), spent(2, "20", 2), spent(3, "30", null))

        assertEquals(rows, filterByAccountScope(rows, ""))
    }

    @Test
    fun `account scope keeps only listed accounts`() {
        val rows = listOf(spent(1, "10", 1), spent(2, "20", 2), spent(3, "30", 3))

        val scoped = filterByAccountScope(rows, "1,3")

        assertEquals(listOf(rows[0], rows[2]), scoped)
    }

    @Test
    fun `legacy rows without an account resolve to the default account`() {
        val legacy = spent(1, "10", null)
        val other = spent(2, "20", 2)

        assertEquals(
            listOf(legacy),
            filterByAccountScope(listOf(legacy, other), "1", defaultAccountId = 1),
        )
        assertTrue(
            filterByAccountScope(listOf(legacy), "1", defaultAccountId = 2).isEmpty(),
        )
    }

    @Test
    fun `legacy rows without an account are kept when the default is unknown`() {
        val legacy = spent(1, "10", null)

        assertEquals(listOf(legacy), filterByAccountScope(listOf(legacy), "1", defaultAccountId = null))
    }

    // --- scopeToPeriod ---

    @Test
    fun `scope to period applies both the date window and the account scope`() {
        val inWindowInScope = spent(10, "10", 1)
        val inWindowOutOfScope = spent(11, "20", 2)
        val outOfWindowInScope = Transaction(
            type = TransactionType.SPENT,
            value = BigDecimal("30"),
            date = date(2026, 11, 30),
            accountId = 1,
        )

        val scoped = scopeToPeriod(
            transactions = listOf(inWindowInScope, inWindowOutOfScope, outOfWindowInScope),
            start = date(2026, 12, 1),
            finish = date(2026, 12, 31),
            accountIds = "1",
        )

        assertEquals(listOf(inWindowInScope), scoped)
    }

    // --- selectableReportPeriods ---

    @Test
    fun `month options keep one period per month newest first`() {
        val november = period(1, LocalDate.of(2026, 11, 1))
        val december = period(2, LocalDate.of(2026, 12, 1))

        val options = selectableReportPeriods(listOf(november, december))

        assertEquals(listOf(december, november), options)
    }

    @Test
    fun `month options prefer a real period over a CSV month bucket`() {
        val bucket = period(1, LocalDate.of(2026, 12, 1), imported = true)
        val real = period(2, LocalDate.of(2026, 12, 3))

        val options = selectableReportPeriods(listOf(bucket, real))

        assertEquals(listOf(real), options)
    }

    @Test
    fun `month options keep the latest real period of a month`() {
        val first = period(1, LocalDate.of(2026, 12, 1))
        val restarted = period(2, LocalDate.of(2026, 12, 10))

        val options = selectableReportPeriods(listOf(first, restarted))

        assertEquals(listOf(restarted), options)
    }

    @Test
    fun `month options keep an imported bucket when it is the only entry of the month`() {
        val bucket = period(1, LocalDate.of(2026, 10, 1), imported = true)

        val options = selectableReportPeriods(listOf(bucket))

        assertEquals(listOf(bucket), options)
    }
}
