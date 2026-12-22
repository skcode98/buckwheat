package com.danilkinkin.buckwheat.util

/**
 * Fixed replacement for a money amount in passive lists. It is unrelated to the real
 * value, so the mask never leaks its magnitude, digit count or decimals.
 */
const val AMOUNT_MASK = "••••••"

/**
 * Masks a formatted money amount for display in passive lists (history/recents).
 *
 * A text mask is used instead of a graphical blur: it is deterministic and unit-testable,
 * keeps the row's layout stable, and works on every supported API level (Modifier.blur
 * needs API 31+). The leading non-digit prefix (currency symbol, sign, the "> " overflow
 * marker) is kept so the row still reads as money; the whole value becomes [AMOUNT_MASK].
 * Blank input stays blank.
 */
fun maskAmountText(formattedAmount: String, mask: String = AMOUNT_MASK): String {
    if (formattedAmount.isBlank()) return formattedAmount
    return formattedAmount.takeWhile { !it.isDigit() } + mask
}
