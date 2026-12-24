package com.danilkinkin.buckwheat.agent.settings

import com.danilkinkin.buckwheat.agent.tools.IntentRouter
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.util.AmountLimits
import java.math.BigDecimal
import java.time.LocalDate

// Why a draft card's Add tap was rejected. ChatScreen maps each case to a string
// resource, so the validator stays pure (no Android dependencies) and testable.
enum class DraftValidationError {
    AMOUNT_INVALID,
    AMOUNT_TOO_LARGE,
    DATE_INVALID,
    CATEGORY_NOT_ALLOWED_FOR_INCOME,
    CATEGORY_UNKNOWN,
    COMMENT_TOO_LONG,
    RULE_BLOCKED,
}

sealed interface DraftValidationResult {
    data class Valid(val amount: BigDecimal, val date: LocalDate) : DraftValidationResult

    data class Invalid(val error: DraftValidationError) : DraftValidationResult
}

// Pure validation for the chat write-action card. Nothing is persisted until
// confirmDraft passes this: the amount must be plausible (shared cap with statement
// parsing), the date ISO-parsable, and the category consistent with the direction
// and with the categories that actually exist in the app.
internal object DraftValidation {
    const val MAX_COMMENT_CHARS = 120

    fun validate(
        draft: PendingTransactionDraft,
        knownCategories: Collection<String> = emptyList(),
    ): DraftValidationResult {
        val amount = IntentRouter.parseMoneyAmount(draft.amount)
        if (amount == null || amount <= BigDecimal.ZERO) {
            return DraftValidationResult.Invalid(DraftValidationError.AMOUNT_INVALID)
        }
        if (amount > AmountLimits.MAX_MONEY) {
            return DraftValidationResult.Invalid(DraftValidationError.AMOUNT_TOO_LARGE)
        }
        val date = runCatching { LocalDate.parse(draft.date.trim()) }.getOrNull()
            ?: return DraftValidationResult.Invalid(DraftValidationError.DATE_INVALID)
        val category = draft.category.trim()
        if (draft.isIncome) {
            // Income rows never carry a spend category (the chip row is hidden too).
            if (category.isNotEmpty()) {
                return DraftValidationResult.Invalid(DraftValidationError.CATEGORY_NOT_ALLOWED_FOR_INCOME)
            }
        } else if (category.isNotEmpty() && !isKnownCategory(category, knownCategories)) {
            return DraftValidationResult.Invalid(DraftValidationError.CATEGORY_UNKNOWN)
        }
        if (draft.comment.length > MAX_COMMENT_CHARS) {
            return DraftValidationResult.Invalid(DraftValidationError.COMMENT_TOO_LONG)
        }
        return DraftValidationResult.Valid(amount = amount, date = date)
    }

    private fun isKnownCategory(category: String, knownCategories: Collection<String>): Boolean =
        SpendCategory.entries.any { it.name.equals(category, ignoreCase = true) } ||
            knownCategories.any { it.equals(category, ignoreCase = true) }
}
