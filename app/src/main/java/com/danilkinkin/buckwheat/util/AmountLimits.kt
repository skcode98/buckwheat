package com.danilkinkin.buckwheat.util

import java.math.BigDecimal

// Shared plausibility ceiling for money entering drafts, voice parsing and the
// keyboard expression evaluator. Matches the notification capture parser's
// MAX_AMOUNT (parser module) so every entry path accepts the same range.
object AmountLimits {
    val MAX_MONEY: BigDecimal = BigDecimal("999999999999")

    fun isPlausible(amount: BigDecimal?): Boolean =
        amount != null && amount > BigDecimal.ZERO && amount <= MAX_MONEY
}
