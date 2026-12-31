package com.danilkinkin.buckwheat.util

import android.content.Context
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.*

// Get localised float divider (',' or '.')
fun getFloatDivider(): String {
    val numberFormat: NumberFormat = NumberFormat.getNumberInstance(Locale.getDefault())

    numberFormat.maximumFractionDigits = 1
    numberFormat.minimumFractionDigits = 1

    val formattedValue = numberFormat.format(1.0)

    return formattedValue.substring(1, 2)
}

private fun CompactUnit.suffix(context: Context): String = when (this) {
    CompactUnit.NONE -> ""
    CompactUnit.THOUSAND -> context.getString(R.string.thousand_numerical_shorthand)
    CompactUnit.LAKH -> context.getString(R.string.lakh_numerical_shorthand)
    CompactUnit.CRORE -> context.getString(R.string.crore_numerical_shorthand)
    CompactUnit.MILLION -> context.getString(R.string.million_numerical_shorthand)
    CompactUnit.BILLION -> context.getString(R.string.billion_numerical_shorthand)
    CompactUnit.TRILLION -> context.getString(R.string.trillion_numerical_shorthand)
}

private fun currencySymbol(currency: ExtendCurrency): String = when (currency.type) {
    ExtendCurrency.Type.FROM_LIST -> currency.value?.let { code ->
        runCatching { Currency.getInstance(code).symbol }.getOrNull()
    }.orEmpty()
    ExtendCurrency.Type.CUSTOM -> currency.value.orEmpty()
    ExtendCurrency.Type.NONE -> ""
}

/**
 * The one display formatter for money. [exact] turns off the lossy display
 * options (compact amounts, hidden decimals) for amount entry and confirmation
 * surfaces; grouping still applies because it never changes the value.
 */
fun numberFormat(
    context: Context,
    value: BigDecimal,
    currency: ExtendCurrency,
    trimDecimalPlaces: Boolean = false,
    forceShowAfterDot: Boolean = false,
    applyRoundValues: Boolean = true,
    maximumFractionDigits: Int = if (forceShowAfterDot) 5 else 2,
    minimumFractionDigits: Int = if (forceShowAfterDot) 1 else 0,
    exact: Boolean = false,
    mask: Boolean = NumberDisplayConfig.maskAmounts,
    moneyFormat: MoneyFormatConfig = NumberDisplayConfig.moneyFormat,
): String {
    if (mask) return AMOUNT_MASK
    val locale = Locale.getDefault()
    val hiddenDecimals = isMoneyDecimalsHidden(
        config = moneyFormat,
        roundValues = NumberDisplayConfig.roundValues,
        exact = exact,
        forceShowAfterDot = forceShowAfterDot,
        applyRoundValues = applyRoundValues,
    )
    var maxDigits = if (hiddenDecimals) 0 else maximumFractionDigits
    var minDigits = if (hiddenDecimals) 0 else minimumFractionDigits

    val compact = !exact && !trimDecimalPlaces && moneyFormat.style === MoneyAmountStyle.COMPACT
    if (compact) {
        val grouping = effectiveMoneyGrouping(moneyFormat.grouping, locale)
        val text = formatCompact(
            value = value,
            grouping = grouping,
            locale = locale,
            // Compact keeps at most one fraction digit ("12.5 L"), and none when
            // decimals are hidden or the caller asked for whole numbers.
            maximumFractionDigits = maxDigits.coerceAtMost(1),
            suffix = { it.suffix(context) },
        )
        val position = moneyFormat.symbolPosition ?: when (currency.type) {
            ExtendCurrency.Type.CUSTOM -> CurrencySymbolPosition.AFTER
            else -> defaultCurrencySymbolPosition(locale, currency.value)
        }
        return "${formatMoneyWithSymbol(text, currencySymbol(currency), position)} "
    }

    var valueFinal = value
    var decimalPlace = ""
    var overflow = false

    if (trimDecimalPlaces) {
        val thousand = BigDecimal(1000)
        val absValue = value.abs()
        valueFinal = if (absValue > thousand.pow(4) * BigDecimal(100)) {
            decimalPlace = context.getString(R.string.trillion_numerical_shorthand)
            overflow = true
            if (value.signum() < 0) (-100).toBigDecimal() else 100.toBigDecimal()
        } else if (absValue >= thousand.pow(4)) {
            decimalPlace = context.getString(R.string.trillion_numerical_shorthand)
            value.movePointLeft(12)
        } else if (absValue >= thousand.pow(3)) {
            decimalPlace = context.getString(R.string.billion_numerical_shorthand)
            value.movePointLeft(9)
        } else if (absValue >= thousand.pow(2)) {
            decimalPlace = context.getString(R.string.million_numerical_shorthand)
            value.movePointLeft(6)
        } else if (absValue >= thousand * BigDecimal(100)) {
            decimalPlace = context.getString(R.string.thousand_numerical_shorthand)
            value.movePointLeft(3)
        } else {
            value
        }
    }

    val groupingOverride = moneyFormat.grouping
    val symbolOverride = moneyFormat.symbolPosition
    val customFormatter = NumberDisplayConfig.customNumberFormat
        .takeIf { it.isNotBlank() && !trimDecimalPlaces }
        ?.let { pattern ->
            runCatching {
                java.text.DecimalFormat(pattern, java.text.DecimalFormatSymbols.getInstance(locale))
            }.getOrNull()
        }
    val formattedValue = if (customFormatter != null) {
        val position = symbolOverride ?: when (currency.type) {
            ExtendCurrency.Type.CUSTOM -> CurrencySymbolPosition.AFTER
            else -> defaultCurrencySymbolPosition(locale, currency.value)
        }
        formatMoneyWithSymbol(customFormatter.format(valueFinal), currencySymbol(currency), position)
    } else if (groupingOverride == null && symbolOverride == null) {
        // Locale-native path (unchanged pre-existing behavior): NumberFormat
        // decides grouping, symbol and spacing.
        val formatter = if (currency.type === ExtendCurrency.Type.FROM_LIST) {
            NumberFormat.getCurrencyInstance(locale)
        } else {
            NumberFormat.getNumberInstance(locale)
        }

        formatter.maximumFractionDigits = maxDigits
        formatter.minimumFractionDigits = minDigits

        if (currency.type === ExtendCurrency.Type.FROM_LIST) formatter.currency =
            Currency.getInstance(currency.value)

        var formatted = formatter.format(valueFinal)

        if (currency.type === ExtendCurrency.Type.CUSTOM) formatted = "$formatted ${currency.value}"
        formatted
    } else {
        val grouping = groupingOverride ?: defaultMoneyGrouping(locale)
        val position = symbolOverride ?: when (currency.type) {
            // Custom symbols have always been appended after the amount.
            ExtendCurrency.Type.CUSTOM -> CurrencySymbolPosition.AFTER
            else -> defaultCurrencySymbolPosition(locale, currency.value)
        }
        val number = formatMoneyNumber(
            value = valueFinal,
            grouping = grouping,
            locale = locale,
            minimumFractionDigits = minDigits,
            maximumFractionDigits = maxDigits,
        )
        formatMoneyWithSymbol(number, currencySymbol(currency), position)
    }

    val prefix = when {
        !overflow -> ""
        value.signum() < 0 -> "< "
        else -> "> "
    }
    return "$prefix$formattedValue $decimalPlace"
}
