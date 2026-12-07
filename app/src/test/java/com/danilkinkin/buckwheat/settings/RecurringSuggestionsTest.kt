package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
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
}
