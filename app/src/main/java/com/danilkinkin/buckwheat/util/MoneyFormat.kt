package com.danilkinkin.buckwheat.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

// Central money display format. It only shapes text: stored amounts, budget math
// and comparisons keep using the raw BigDecimal everywhere.
//
// Exactness rule (do not weaken): compact amounts and hidden decimals are display
// conveniences and are never applied to amount entry or confirmation surfaces.
// Those call `numberFormat(..., exact = true)`: the amount editor input
// (visualTransformationAsCurrency / TextFieldWithPaddings), transaction
// confirmations (RecurringChargeConfirmSheet, PendingCapturesSheet). Statement
// import and bill breakdown render amounts with toPlainString() and never go
// through this formatter at all. Grouping is exact (only separators change) and
// stays active even for exact surfaces.

/** Full amount ("12,34,567.89") or abbreviated ("12.5 L"). */
enum class MoneyAmountStyle { FULL, COMPACT }

/** Fraction digits on display. Null means "legacy": follow the Round values toggle. */
enum class MoneyDecimals { SHOWN, HIDDEN }

/** Indian lakh/crore grouping (1,23,456) or Western thousands (123,456). */
enum class MoneyGrouping { INDIAN, WESTERN }

/** Currency symbol placed before or after the amount. */
enum class CurrencySymbolPosition { BEFORE, AFTER }

/**
 * The user's money display choices. Every field defaults to null/legacy values,
 * so `MoneyFormatConfig()` renders exactly like the app did before this setting:
 * locale grouping, locale symbol placement, currency fraction digits and the
 * Round values toggle.
 */
data class MoneyFormatConfig(
    val style: MoneyAmountStyle = MoneyAmountStyle.FULL,
    val decimals: MoneyDecimals? = null,
    val grouping: MoneyGrouping? = null,
    val symbolPosition: CurrencySymbolPosition? = null,
)

/** Parses the four stored strings; unknown or missing values fall back to the default. */
fun parseMoneyFormatConfig(
    style: String? = null,
    decimals: String? = null,
    grouping: String? = null,
    symbolPosition: String? = null,
): MoneyFormatConfig = MoneyFormatConfig(
    style = MoneyAmountStyle.entries.firstOrNull { it.name == style } ?: MoneyAmountStyle.FULL,
    decimals = MoneyDecimals.entries.firstOrNull { it.name == decimals },
    grouping = MoneyGrouping.entries.firstOrNull { it.name == grouping },
    symbolPosition = CurrencySymbolPosition.entries.firstOrNull { it.name == symbolPosition },
)

/**
 * Whether fraction digits are dropped from display. `exact` surfaces (amount
 * input, confirmations) always keep their digits; an explicit Shown/Hidden choice
 * wins over the legacy Round values toggle.
 */
fun isMoneyDecimalsHidden(
    config: MoneyFormatConfig,
    roundValues: Boolean,
    exact: Boolean = false,
    forceShowAfterDot: Boolean = false,
    applyRoundValues: Boolean = true,
): Boolean {
    if (exact) return false
    return when (config.decimals) {
        MoneyDecimals.HIDDEN -> true
        MoneyDecimals.SHOWN -> false
        null -> applyRoundValues && roundValues && !forceShowAfterDot
    }
}

/** The grouping actually used: the explicit choice, otherwise the locale's own. */
fun effectiveMoneyGrouping(
    config: MoneyGrouping?,
    locale: Locale = Locale.getDefault(),
): MoneyGrouping = config ?: defaultMoneyGrouping(locale)

/**
 * The grouping the current locale already uses, so the default setting keeps the
 * exact pre-existing output. Detected by formatting a sample number: Indian
 * grouping puts a two-digit group before the final three ("12,34,567").
 */
fun defaultMoneyGrouping(locale: Locale = Locale.getDefault()): MoneyGrouping =
    groupingFromFormattedSample(NumberFormat.getIntegerInstance(locale).format(1234567))

/** Detects Indian (two-digit penultimate group) vs Western grouping in a sample. */
fun groupingFromFormattedSample(formatted: String): MoneyGrouping {
    val groupSizes = mutableListOf<Int>()
    var current = 0
    for (char in formatted) {
        if (char.isDigit()) {
            current++
        } else if (current > 0) {
            groupSizes += current
            current = 0
        }
    }
    if (current > 0) groupSizes += current
    val indian = groupSizes.size >= 3 && groupSizes[groupSizes.size - 2] == 2
    return if (indian) MoneyGrouping.INDIAN else MoneyGrouping.WESTERN
}

/**
 * The symbol placement the current locale already uses, so the default setting
 * keeps the exact pre-existing output.
 */
fun defaultCurrencySymbolPosition(
    locale: Locale = Locale.getDefault(),
    currencyCode: String? = null,
): CurrencySymbolPosition {
    val formatter = NumberFormat.getCurrencyInstance(locale)
    if (!currencyCode.isNullOrBlank()) {
        runCatching { formatter.currency = Currency.getInstance(currencyCode) }
    }
    val symbol = formatter.currency?.symbol ?: return CurrencySymbolPosition.BEFORE
    val formatted = formatter.format(1234)
    val symbolIndex = formatted.indexOf(symbol)
    val digitIndex = formatted.indexOfFirst { it.isDigit() }
    if (symbolIndex < 0 || digitIndex < 0) return CurrencySymbolPosition.BEFORE
    return if (symbolIndex > digitIndex) CurrencySymbolPosition.AFTER else CurrencySymbolPosition.BEFORE
}

/**
 * Groups whole-part digits. Western repeats a three-digit group; Indian keeps
 * the final three and then two-digit groups (1,23,45,678). Implemented by hand
 * because Java's DecimalFormat only supports one grouping size.
 */
fun groupDigits(digits: String, grouping: MoneyGrouping, separator: Char): String {
    if (digits.length <= 3) return digits
    val step = if (grouping == MoneyGrouping.INDIAN) 2 else 3
    val builder = StringBuilder()
    var end = digits.length - 3
    builder.append(digits.substring(end))
    while (end > 0) {
        val start = (end - step).coerceAtLeast(0)
        builder.insert(0, digits.substring(start, end) + separator)
        end = start
    }
    return builder.toString()
}

private fun String.localizeDigits(symbols: DecimalFormatSymbols): String =
    map { char ->
        if (char in '0'..'9') symbols.zeroDigit + (char - '0') else char
    }.joinToString("")

/**
 * Formats [value] with the requested digit grouping and HALF_EVEN rounding,
 * using the locale's own separators, minus sign and digit shapes. Display only:
 * the value itself is never modified.
 */
fun formatMoneyNumber(
    value: BigDecimal,
    grouping: MoneyGrouping,
    locale: Locale = Locale.getDefault(),
    minimumFractionDigits: Int = 0,
    maximumFractionDigits: Int = 2,
): String {
    val max = maximumFractionDigits.coerceAtLeast(0)
    val min = minimumFractionDigits.coerceIn(0, max)
    val symbols = DecimalFormatSymbols.getInstance(locale)

    val rounded = value.setScale(max, RoundingMode.HALF_EVEN)
    val negative = rounded.signum() < 0
    val abs = rounded.abs()

    var fraction = abs.remainder(BigDecimal.ONE)
        .movePointRight(max)
        .toBigInteger()
        .toString()
        .padStart(max, '0')
    while (fraction.length > min && fraction.endsWith('0')) fraction = fraction.dropLast(1)

    val whole = groupDigits(abs.toBigInteger().toString(), grouping, symbols.groupingSeparator)

    val sign = if (negative) symbols.minusSign.toString() else ""
    val decimal = if (fraction.isEmpty()) "" else symbols.decimalSeparator + fraction
    return (sign + whole + decimal).localizeDigits(symbols)
}

/** Wraps a formatted number in the currency symbol at the requested side. */
fun formatMoneyWithSymbol(
    number: String,
    symbol: String,
    position: CurrencySymbolPosition,
): String {
    if (symbol.isBlank()) return number
    return when (position) {
        CurrencySymbolPosition.BEFORE -> "$symbol$number"
        CurrencySymbolPosition.AFTER -> "$number $symbol"
    }
}

/** Magnitude unit picked by compact formatting. */
enum class CompactUnit { NONE, THOUSAND, LAKH, CRORE, MILLION, BILLION, TRILLION }

/** A value scaled down to its compact unit ("1250000" -> 12.5 LAKH). */
data class CompactAmount(val value: BigDecimal, val unit: CompactUnit)

private val THOUSAND = BigDecimal(1_000)
private val LAKH = BigDecimal(100_000)
private val CRORE = BigDecimal(10_000_000)
private val MILLION = BigDecimal(1_000_000)
private val BILLION = BigDecimal(1_000_000_000)
private val TRILLION = BigDecimal(1_000_000_000_000)

/**
 * Scales [value] to the largest compact unit of [grouping]. Indian uses
 * thousand/lakh/crore, Western uses thousand/million/billion/trillion. The value
 * is only divided by a power of ten, so no precision is lost before rounding.
 */
fun compactAmount(value: BigDecimal, grouping: MoneyGrouping): CompactAmount {
    val abs = value.abs()
    fun scaled(divisor: BigDecimal, unit: CompactUnit) = CompactAmount(value.divide(divisor), unit)
    return when (grouping) {
        MoneyGrouping.INDIAN -> when {
            abs >= CRORE -> scaled(CRORE, CompactUnit.CRORE)
            abs >= LAKH -> scaled(LAKH, CompactUnit.LAKH)
            abs >= THOUSAND -> scaled(THOUSAND, CompactUnit.THOUSAND)
            else -> CompactAmount(value, CompactUnit.NONE)
        }
        MoneyGrouping.WESTERN -> when {
            abs >= TRILLION -> scaled(TRILLION, CompactUnit.TRILLION)
            abs >= BILLION -> scaled(BILLION, CompactUnit.BILLION)
            abs >= MILLION -> scaled(MILLION, CompactUnit.MILLION)
            abs >= THOUSAND -> scaled(THOUSAND, CompactUnit.THOUSAND)
            else -> CompactAmount(value, CompactUnit.NONE)
        }
    }
}

/**
 * Compact text ("12.5 L", "1.2 M"). [suffix] supplies the unit label so this stays
 * pure and unit-testable while the app resolves localised strings.
 */
fun formatCompact(
    value: BigDecimal,
    grouping: MoneyGrouping,
    locale: Locale = Locale.getDefault(),
    maximumFractionDigits: Int = 1,
    suffix: (CompactUnit) -> String = { it.name },
): String {
    val compacted = compactAmount(value, grouping)
    val number = formatMoneyNumber(
        value = compacted.value,
        grouping = grouping,
        locale = locale,
        minimumFractionDigits = 0,
        maximumFractionDigits = maximumFractionDigits,
    )
    val unit = suffix(compacted.unit)
    return if (unit.isEmpty()) number else "$number $unit"
}
