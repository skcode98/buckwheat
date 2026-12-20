package com.danilkinkin.buckwheat.agent.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class DraftValidationTest {

    private fun draft(
        amount: String = "12.50",
        date: String = "2026-12-20",
        category: String = "FOOD",
        isIncome: Boolean = false,
        comment: String = "lunch",
    ) = PendingTransactionDraft(
        conversationId = 1,
        amount = amount,
        comment = comment,
        date = date,
        category = category,
        isIncome = isIncome,
    )

    private fun errorFor(draft: PendingTransactionDraft, known: Collection<String> = emptyList()) =
        (DraftValidation.validate(draft, known) as DraftValidationResult.Invalid).error

    @Test
    fun validSpendDraftParsesAmountAndDate() {
        val result = DraftValidation.validate(draft())

        assertTrue(result is DraftValidationResult.Valid)
        result as DraftValidationResult.Valid
        assertEquals(BigDecimal("12.50"), result.amount)
        assertEquals(LocalDate.of(2026, 12, 20), result.date)
    }

    @Test
    fun zeroAndNegativeAmountsAreRejected() {
        assertEquals(
            DraftValidationError.AMOUNT_INVALID,
            errorFor(draft(amount = "0")),
        )
        assertEquals(
            DraftValidationError.AMOUNT_INVALID,
            errorFor(draft(amount = "-5")),
        )
        assertEquals(
            DraftValidationError.AMOUNT_INVALID,
            errorFor(draft(amount = "not money")),
        )
    }

    @Test
    fun amountAtCapIsAcceptedAndAboveCapIsRejected() {
        assertTrue(
            DraftValidation.validate(draft(amount = "999999999999")) is DraftValidationResult.Valid
        )
        assertEquals(
            DraftValidationError.AMOUNT_TOO_LARGE,
            errorFor(draft(amount = "1000000000000")),
        )
    }

    @Test
    fun invalidDateIsRejected() {
        assertEquals(
            DraftValidationError.DATE_INVALID,
            errorFor(draft(date = "20-12-2026")),
        )
    }

    @Test
    fun incomeWithCategoryIsRejected() {
        assertEquals(
            DraftValidationError.CATEGORY_NOT_ALLOWED_FOR_INCOME,
            errorFor(draft(isIncome = true, category = "FOOD")),
        )
    }

    @Test
    fun incomeWithoutCategoryIsValid() {
        assertTrue(
            DraftValidation.validate(draft(isIncome = true, category = "")) is
                DraftValidationResult.Valid
        )
    }

    @Test
    fun unknownCategoryIsRejected() {
        assertEquals(
            DraftValidationError.CATEGORY_UNKNOWN,
            errorFor(draft(category = "MADE_UP")),
        )
    }

    @Test
    fun savedCustomCategoryIsAccepted() {
        assertTrue(
            DraftValidation.validate(
                draft(category = "Pets"),
                knownCategories = listOf("Pets"),
            ) is DraftValidationResult.Valid
        )
    }

    @Test
    fun overlongCommentIsRejected() {
        assertEquals(
            DraftValidationError.COMMENT_TOO_LONG,
            errorFor(draft(comment = "x".repeat(DraftValidation.MAX_COMMENT_CHARS + 1))),
        )
    }
}
