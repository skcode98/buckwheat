package com.danilkinkin.buckwheat.util

import java.math.BigDecimal
import java.math.RoundingMode

private val plainMoney = Regex("""(?:\d+(?:[.,]\d{0,2})?|[.,]\d{1,2})""")
private val groupedMoney = Regex("""[1-9]\d{0,2}(?:,\d{3})+(?:\.\d{1,2})?|[1-9]\d?(?:,\d{2})+,\d{3}(?:\.\d{1,2})?""")
private val europeanMoney = Regex("""[1-9]\d{0,2}(?:\.\d{3})+,\d{1,2}""")

// A typed amount is one number. Never salvage digits from invalid text or expressions.
fun parseMoneyInput(raw: String): BigDecimal? {
    val text = raw.trim()
    if (text.length !in 1..64) return null
    val digits = text.removePrefix("-")
    val normalized = when {
        plainMoney.matches(digits) -> digits.replace(',', '.')
        groupedMoney.matches(digits) -> digits.replace(",", "")
        europeanMoney.matches(digits) -> digits.replace(".", "").replace(',', '.')
        else -> return null
    }
    val amount = normalized.toBigDecimalOrNull() ?: return null
    return if (text.startsWith("-")) -amount else amount
}

fun parsePositiveMoney(raw: String): BigDecimal? = parseMoneyInput(raw)?.takeIf { it.signum() > 0 }

fun BigDecimal.isZero(): Boolean = this.signum() == 0

fun BigDecimal.isEquals(second: BigDecimal): Boolean =
    this.setScale(2, RoundingMode.HALF_EVEN) == second.setScale(2, RoundingMode.HALF_EVEN)

private val currencyAmount = Regex(
    """(?i)(?:\p{Sc}|[a-z]{3}|rs\.?)?\s*([0-9.,]+)\s*(?:\p{Sc}|[a-z]{3}|rs\.?)?"""
)

// Voice and receipt drafts must contain one positive price, optionally currency-labelled.
fun parseAmountToBigDecimal(raw: String): BigDecimal? {
    if (raw.length > 80) return null
    val digits = currencyAmount.matchEntire(raw.trim())?.groupValues?.get(1) ?: return null
    return parsePositiveMoney(digits)
}

// clamp(3.5f, 6.7f) > [0.0f, 1.0f]
fun Float.clamp(min: Float, max: Float): Float = (1f - ((this.coerceIn(min, max) - min) / (max - min)))
