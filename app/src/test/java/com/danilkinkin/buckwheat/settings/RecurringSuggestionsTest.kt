package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.recurring.RecurringCadence
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class RecurringSuggestionsTest {

    private fun tx(
        day: LocalDate,
        amount: String,
        comment: String,
        type: TransactionType = TransactionType.SPENT,
    ): Transaction = Transaction(
        type = type,
        value = BigDecimal(amount),
        date = day.toDate(),
        comment = comment,
    )

    private val today: LocalDate = LocalDate.of(2026, 12, 7)

    @Test
    fun monthlyMerchantIsSuggested() {
        val txs = listOf(
            tx(LocalDate.of(2026, 9, 5), "499", "Gym Membership"),
            tx(LocalDate.of(2026, 10, 5), "499", "Gym Membership"),
            tx(LocalDate.of(2026, 11, 5), "499", "Gym Membership"),
            tx(LocalDate.of(2026, 12, 5), "499", "Gym Membership"),
        )

        val suggestions = RecurringSuggestions.detect(txs, emptyList(), today)

        assertEquals(1, suggestions.size)
        assertEquals("Gym Membership", suggestions[0].comment)
        assertEquals(0, BigDecimal("499.00").compareTo(suggestions[0].amount))
        assertEquals(5, suggestions[0].dayOfMonth)
        assertEquals(4, suggestions[0].occurrences)
    }

    @Test
    fun irregularCadenceIsNotSuggested() {
        val txs = listOf(
            tx(LocalDate.of(2026, 9, 1), "100", "Random Shop"),
            tx(LocalDate.of(2026, 9, 20), "100", "Random Shop"),
            tx(LocalDate.of(2026, 11, 2), "100", "Random Shop"),
            tx(LocalDate.of(2026, 12, 5), "100", "Random Shop"),
        )

        assertTrue(RecurringSuggestions.detect(txs, emptyList(), today).isEmpty())
    }

    @Test
    fun unstableAmountsAreNotSuggested() {
        val txs = listOf(
            tx(LocalDate.of(2026, 9, 5), "100", "Cafe"),
            tx(LocalDate.of(2026, 10, 5), "250", "Cafe"),
            tx(LocalDate.of(2026, 11, 5), "120", "Cafe"),
            tx(LocalDate.of(2026, 12, 5), "900", "Cafe"),
        )

        assertTrue(RecurringSuggestions.detect(txs, emptyList(), today).isEmpty())
    }

    @Test
    fun onlyTwoOccurrencesAreNotEnough() {
        val txs = listOf(
            tx(LocalDate.of(2026, 11, 5), "499", "Gym"),
            tx(LocalDate.of(2026, 12, 5), "499", "Gym"),
        )

        assertTrue(RecurringSuggestions.detect(txs, emptyList(), today).isEmpty())
    }

    @Test
    fun staleMerchantIsNotSuggested() {
        val txs = listOf(
            tx(LocalDate.of(2026, 6, 5), "499", "Old Gym"),
            tx(LocalDate.of(2026, 7, 5), "499", "Old Gym"),
            tx(LocalDate.of(2026, 8, 5), "499", "Old Gym"),
        )

        assertTrue(RecurringSuggestions.detect(txs, emptyList(), today).isEmpty())
    }

    @Test
    fun existingTemplateSuppressesSuggestion() {
        val txs = listOf(
            tx(LocalDate.of(2026, 10, 5), "499", "Gym Membership"),
            tx(LocalDate.of(2026, 11, 5), "499", "Gym Membership"),
            tx(LocalDate.of(2026, 12, 5), "499", "Gym Membership"),
        )
        val templates = listOf(
            RecurringTemplate(amount = BigDecimal("499"), comment = "Gym Membership", dayOfMonth = 5),
        )

        assertTrue(RecurringSuggestions.detect(txs, templates, today).isEmpty())
    }

    @Test
    fun incomeIsIgnored() {
        val txs = listOf(
            tx(LocalDate.of(2026, 10, 5), "50000", "Salary", TransactionType.INCOME),
            tx(LocalDate.of(2026, 11, 5), "50000", "Salary", TransactionType.INCOME),
            tx(LocalDate.of(2026, 12, 5), "50000", "Salary", TransactionType.INCOME),
        )

        assertTrue(RecurringSuggestions.detect(txs, emptyList(), today).isEmpty())
    }

    @Test
    fun quarterlyMerchantIsSuggested() {
        val txs = listOf(
            tx(LocalDate.of(2026, 2, 10), "1200", "Insurance"),
            tx(LocalDate.of(2026, 5, 10), "1200", "Insurance"),
            tx(LocalDate.of(2026, 8, 10), "1200", "Insurance"),
            tx(LocalDate.of(2026, 11, 10), "1200", "Insurance"),
        )

        val suggestion = RecurringSuggestions.detect(txs, emptyList(), today).single()

        assertEquals(RecurringCadence.Quarterly, suggestion.cadence)
        assertNull(suggestion.dayOfMonth)
        assertEquals(4, suggestion.occurrences)
        // 1200 * 30.4 / 91.25
        assertEquals(0, BigDecimal("399.78").compareTo(suggestion.monthlyCost))
    }

    @Test
    fun twentyPercentAmountToleranceIsInclusive() {
        val accepted = listOf(
            tx(LocalDate.of(2026, 10, 5), "100", "Cafe"),
            tx(LocalDate.of(2026, 11, 5), "100", "Cafe"),
            tx(LocalDate.of(2026, 12, 5), "120", "Cafe"),
        )
        assertEquals(1, RecurringSuggestions.detect(accepted, emptyList(), today).size)

        val rejected = listOf(
            tx(LocalDate.of(2026, 10, 5), "100", "Cafe"),
            tx(LocalDate.of(2026, 11, 5), "100", "Cafe"),
            tx(LocalDate.of(2026, 12, 5), "121", "Cafe"),
        )
        assertTrue(RecurringSuggestions.detect(rejected, emptyList(), today).isEmpty())
    }

    @Test
    fun sixtyPercentGapFitIsSuggested() {
        // Gaps oldest-first: 30, 60, 30, 30, 60 -> 3 of 5 fit the monthly window.
        val txs = listOf(
            tx(LocalDate.of(2026, 5, 4), "500", "Broadband"),
            tx(LocalDate.of(2026, 6, 3), "500", "Broadband"),
            tx(LocalDate.of(2026, 8, 2), "500", "Broadband"),
            tx(LocalDate.of(2026, 9, 1), "500", "Broadband"),
            tx(LocalDate.of(2026, 10, 1), "500", "Broadband"),
            tx(LocalDate.of(2026, 11, 30), "500", "Broadband"),
        )

        val suggestion = RecurringSuggestions.detect(txs, emptyList(), today).single()

        assertEquals(RecurringCadence.Monthly, suggestion.cadence)
    }

    @Test
    fun staleCutoffDependsOnCadence() {
        // Weekly series last seen 24 days ago: more than two 7-day cycles -> stale.
        val txs = listOf(
            tx(LocalDate.of(2026, 10, 30), "99", "Streaming"),
            tx(LocalDate.of(2026, 11, 6), "99", "Streaming"),
            tx(LocalDate.of(2026, 11, 13), "99", "Streaming"),
        )

        assertTrue(RecurringSuggestions.detect(txs, emptyList(), today).isEmpty())
    }

    @Test
    fun quarterlyStaysFreshLongerThanMonthly() {
        val txs = listOf(
            tx(LocalDate.of(2025, 10, 10), "1200", "Insurance"),
            tx(LocalDate.of(2026, 1, 10), "1200", "Insurance"),
            tx(LocalDate.of(2026, 4, 10), "1200", "Insurance"),
            tx(LocalDate.of(2026, 7, 10), "1200", "Insurance"),
        )

        // Last seen ~150 days before today: monthly would be stale, quarterly is not.
        assertEquals(
            RecurringCadence.Quarterly,
            RecurringSuggestions.detect(txs, emptyList(), today).single().cadence,
        )
    }

    @Test
    fun weeklyMonthlyCostIsNormalized() {
        val txs = listOf(
            tx(LocalDate.of(2026, 11, 16), "700", "Groceries"),
            tx(LocalDate.of(2026, 11, 23), "700", "Groceries"),
            tx(LocalDate.of(2026, 11, 30), "700", "Groceries"),
        )

        val suggestion = RecurringSuggestions.detect(txs, emptyList(), today).single()

        assertEquals(RecurringCadence.Weekly, suggestion.cadence)
        assertEquals(0, BigDecimal("3040.00").compareTo(suggestion.monthlyCost))
    }

    @Test
    fun overdueSuggestionReportsMissedCycle() {
        val txs = listOf(
            tx(LocalDate.of(2026, 9, 5), "499", "Gym"),
            tx(LocalDate.of(2026, 10, 5), "499", "Gym"),
            tx(LocalDate.of(2026, 11, 5), "499", "Gym"),
        )

        val suggestion = RecurringSuggestions.detect(txs, emptyList(), today).single()

        assertTrue(suggestion.isOverdue)
        assertEquals(LocalDate.of(2026, 12, 5), suggestion.nextDate)
    }
}
