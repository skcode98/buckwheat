package com.danilkinkin.buckwheat.wallet

import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class BudgetSuggestionTest {

    private fun spend(
        amount: String,
        date: LocalDate,
        type: TransactionType = TransactionType.SPENT,
        deleted: Boolean = false,
        marker: Boolean = false,
    ) = Transaction(
        type = type,
        value = BigDecimal(amount),
        date = date.toDate(),
        isDeleted = deleted,
        isBudgetMarker = marker,
        accountId = 1,
    )

    private fun period(
        id: Int,
        start: LocalDate,
        finish: LocalDate,
        budget: String,
        spent: String = "0",
    ): BudgetPeriod = BudgetPeriod(
        budget = BigDecimal(budget),
        startDate = start.toDate(),
        finishDate = finish.toDate(),
        actualFinishDate = finish.toDate(),
        currencyCode = "INR",
        totalSpent = BigDecimal(spent),
    ).also { it.id = id }

    private fun archived(
        periodId: Int,
        amount: String,
        date: LocalDate,
        comment: String = "",
    ) = ArchivedTransaction(
        periodId = periodId,
        type = TransactionType.SPENT,
        value = BigDecimal(amount),
        date = date.toDate(),
        comment = comment,
        accountId = 1,
    )

    private fun monthPoint(amount: String, year: Int, month: Int, day: Int = 5) =
        spend(amount, LocalDate.of(year, month, day))

    @Test
    fun averagesSelectedCompletedMonthsAndExcludesCurrentMonth() {
        val today = LocalDate.of(2027, 1, 15)
        val spends = listOf(
            monthPoint("100", 2026, 10),
            monthPoint("200", 2026, 11),
            monthPoint("300", 2026, 12),
            monthPoint("999", 2027, 1),
        )
        val history = buildBudgetHistory(spends, emptyList(), emptyList(), today)

        assertEquals(3, history.months.size)
        assertEquals(BigDecimal("200.00"), history.suggestionFor(BudgetLookback.THREE)?.average)
        assertEquals(BigDecimal("200"), history.suggestionFor(BudgetLookback.THREE)?.suggested)
        assertEquals(BigDecimal("300"), history.suggestionFor(BudgetLookback.ONE)?.suggested)
        assertEquals(LocalDate.of(2026, 10, 1), history.suggestionFor(BudgetLookback.ALL)?.from)
        assertEquals(LocalDate.of(2026, 12, 31), history.suggestionFor(BudgetLookback.ALL)?.to)
    }

    @Test
    fun excludesNonSpendsDeletedAndBudgetMarkers() {
        val today = LocalDate.of(2027, 1, 15)
        val spends = listOf(
            monthPoint("100", 2026, 12),
            spend("500", LocalDate.of(2026, 12, 6), type = TransactionType.INCOME),
            spend("400", LocalDate.of(2026, 12, 7), deleted = true),
            spend("300", LocalDate.of(2026, 12, 8), marker = true),
        )
        val history = buildBudgetHistory(spends, emptyList(), emptyList(), today)

        assertEquals(1, history.months.size)
        assertEquals(BigDecimal("100"), history.months.single().spent)
    }

    @Test
    fun archivedCopyOfActiveSpendIsNotCountedTwice() {
        val today = LocalDate.of(2026, 12, 1)
        val active = spend("100", LocalDate.of(2026, 11, 5))
        val history = buildBudgetHistory(
            activeSpends = listOf(active),
            archivedTransactions = listOf(
                archived(1, "100", LocalDate.of(2026, 11, 5)),
                archived(1, "50", LocalDate.of(2026, 10, 5)),
            ),
            budgetPeriods = emptyList(),
            today = today,
        )

        assertEquals(2, history.months.size)
        assertEquals(BigDecimal("150"), history.suggestionFor(BudgetLookback.ALL)?.totalSpent)
        assertEquals(BigDecimal("75.00"), history.suggestionFor(BudgetLookback.ALL)?.average)
        assertEquals(BigDecimal("75"), history.suggestionFor(BudgetLookback.ALL)?.suggested)
    }

    @Test
    fun periodMonthWithBudgetButNoSpendsCountsAsZeroMonth() {
        val today = LocalDate.of(2027, 1, 15)
        val spends = listOf(monthPoint("300", 2026, 12))
        val periods = listOf(
            period(1, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), "500"),
            period(2, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), "500", "300"),
        )
        val history = buildBudgetHistory(spends, emptyList(), periods, today)

        assertEquals(2, history.months.size)
        assertEquals(BigDecimal.ZERO, history.months.first().spent)
        assertEquals(BigDecimal("150.00"), history.suggestionFor(BudgetLookback.THREE)?.average)
        assertEquals(BigDecimal("500"), history.months.first().budget)
    }

    @Test
    fun previousPeriodsRespectLookbackWindow() {
        val today = LocalDate.of(2026, 12, 15)
        val periods = listOf(
            period(1, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), "100"),
            period(2, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31), "200"),
            period(3, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), "300"),
        )
        val history = buildBudgetHistory(emptyList(), emptyList(), periods, today)

        assertEquals(listOf(3), history.previousFor(BudgetLookback.ONE, today).map { it.id })
        assertEquals(listOf(3, 2), history.previousFor(BudgetLookback.THREE, today).map { it.id })
        assertEquals(listOf(3, 2, 1), history.previousFor(BudgetLookback.ALL, today).map { it.id })
        assertEquals(30, history.previousFor(BudgetLookback.ONE, today).single().days)
    }

    @Test
    fun suggestionRoundsUpToAFriendlyValue() {
        assertEquals(BigDecimal("5"), roundBudgetSuggestion(BigDecimal("0.5")))
        assertEquals(BigDecimal("45"), roundBudgetSuggestion(BigDecimal("42")))
        assertEquals(BigDecimal("110"), roundBudgetSuggestion(BigDecimal("101")))
        assertEquals(BigDecimal("1100"), roundBudgetSuggestion(BigDecimal("1001")))
        assertEquals(BigDecimal.ZERO, roundBudgetSuggestion(BigDecimal.ZERO))
    }

    @Test
    fun emptyHistoryHasNoSuggestion() {
        val history = buildBudgetHistory(emptyList(), emptyList(), emptyList(), LocalDate.of(2026, 12, 15))
        assertTrue(history.months.isEmpty())
        assertNull(history.suggestionFor(BudgetLookback.THREE))
    }
}
