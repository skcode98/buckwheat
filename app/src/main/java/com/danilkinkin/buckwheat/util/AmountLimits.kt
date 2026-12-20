package com.danilkinkin.buckwheat.util

import java.math.BigDecimal

// Shared plausibility ceiling for money entering drafts, voice parsing and the
// keyboard expression evaluator. Matches the notification capture parser's
// MAX_AMOUNT (parser module) so every entry path accepts the same range.
object AmountLimits {
    val MAX_MONEY: BigDecimal = BigDecimal("999999999999")

    // Whole-digit cap for typed amounts: MAX_MONEY has exactly this many digits.
    const val MAX_WHOLE_DIGITS: Int = 12

    fun isPlausible(amount: BigDecimal?): Boolean =
        amount != null && amount > BigDecimal.ZERO && amount <= MAX_MONEY
}
