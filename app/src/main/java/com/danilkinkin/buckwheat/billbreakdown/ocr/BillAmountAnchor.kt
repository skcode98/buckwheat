package com.danilkinkin.buckwheat.billbreakdown.ocr

import java.math.BigDecimal

// FR-12: a model-read amount is only accepted when the same value literally
// appears in the OCR/source text. Mismatches are rejected (null / dropped item),
// never "corrected" to a nearby number. Grouping separators are normalized so
// "1,299.00", "1.299,00" and "1299" all match the value 1299.
internal object BillAmountAnchor {

    // Digit groups with optional thousands separators and up to two decimals.
    private val NUMBER = Regex("""\d{1,3}(?:[ .,]\d{3})+(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?""")

    fun amountsIn(text: String): Set<BigDecimal> {
        val out = mutableSetOf<BigDecimal>()
        NUMBER.findAll(text).forEach { match ->
            out += candidates(match.value)
        }
        return out
    }

    fun isAnchored(amount: BigDecimal, sourceAmounts: Set<BigDecimal>): Boolean =
        sourceAmounts.any { it.compareTo(amount) == 0 }

    private fun candidates(token: String): List<BigDecimal> {
        val text = token.trim()
        if (text.isEmpty()) return emptyList()
        val lastSep = text.indexOfLast { it == '.' || it == ',' || it == ' ' }
        if (lastSep < 0) return listOfNotNull(digitsToAmount(text))

        val separator = text[lastSep]
        val decimals = text.length - lastSep - 1
        val result = mutableListOf<BigDecimal>()
        if (separator != ' ' && decimals in 1..2) {
            // Last separator is the decimal mark; every earlier one is grouping.
            val integer = text.substring(0, lastSep).filter { it.isDigit() }
            val fraction = text.substring(lastSep + 1)
            if (integer.isNotEmpty() && fraction.all { it.isDigit() }) {
                runCatching { BigDecimal("$integer.$fraction") }.getOrNull()?.let { result += it }
            }
        } else {
            // Thousands grouping only ("1,299", "1 299", "1.299").
            text.filter { it.isDigit() }.let { digits -> digitsToAmount(digits) }?.let { result += it }
        }
        return result
    }

    private fun digitsToAmount(digits: String): BigDecimal? =
        digits.takeIf { it.isNotEmpty() && it.all { c -> c.isDigit() } }
            ?.let { runCatching { BigDecimal(it) }.getOrNull() }
}
