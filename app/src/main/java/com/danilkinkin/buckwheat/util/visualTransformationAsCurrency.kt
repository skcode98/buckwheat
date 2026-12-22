package com.danilkinkin.buckwheat.util

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.tooling.preview.Preview
import com.danilkinkin.buckwheat.data.ExtendCurrency
import java.math.BigDecimal
import java.util.Currency
import kotlin.math.min

private const val DEFAULT_FRACTION_DIGITS = 2
private const val MAX_FRACTION_DIGITS = 4

// Fraction digits an amount in this currency can have: the ISO currency's own
// precision for currencies from the list (JPY 0, USD 2, KWD 3, CLF 4), 2 for
// custom/unknown currencies.
fun ExtendCurrency.maxFractionDigits(): Int {
    if (type !== ExtendCurrency.Type.FROM_LIST) return DEFAULT_FRACTION_DIGITS
    val code = value ?: return DEFAULT_FRACTION_DIGITS
    return try {
        val digits = Currency.getInstance(code).defaultFractionDigits
        if (digits < 0) DEFAULT_FRACTION_DIGITS else digits.coerceAtMost(MAX_FRACTION_DIGITS)
    } catch (e: Exception) {
        DEFAULT_FRACTION_DIGITS
    }
}

fun getAnnotatedString(
    value: String,
    hintParts: List<Pair<Int, Int>>,
    styles: List<SpanStyle>,
): AnnotatedString {
    val builder = AnnotatedString.Builder(value)
    hintParts.forEachIndexed { index, part ->
        builder.addStyle(styles[index], part.first, part.second)
    }
    return builder.toAnnotatedString()
}

fun getAnnotatedString(
    value: String,
    hintParts: List<Pair<Int, Int>>,
    hintColor: Color,
): AnnotatedString {
    return getAnnotatedString(value, hintParts, hintParts.map { SpanStyle(color = hintColor) })
}

fun getAnnotatedString(
    value: String,
    hintPart: Pair<Int, Int>,
    hintColor: Color,
): AnnotatedString {
    return getAnnotatedString(value, listOf(hintPart), hintColor)
}

private fun calcShift(before: String, after: String, position: Int): Int {
    var shift = 0

    for (i in 0 until position) {
        while (i < before.length && i + shift < after.length && (before[i] != after[i + shift])) {
            shift += 1
        }
    }

    return shift
}

private fun visualTransformationAsCurrency(
    context: Context,
    input: AnnotatedString,
    currency: ExtendCurrency,
    hintColor: Color,
    maxFractionDigits: Int = currency.maxFractionDigits(),
): TransformedText {
    val floatDivider = getFloatDivider()
    val fixed = tryConvertStringToNumber(input.text, maxFractionDigits)

    val rawNumber = fixed.second
    val hasDot = rawNumber.contains(".")
    val whole = rawNumber.substringBefore(".")
    val fraction = rawNumber.substringAfter(".", "")

    // Amount entry is exact: never abbreviate or hide digits while typing.
    val currSymbol = numberFormat(
        context,
        BigDecimal.ZERO,
        currency,
        maximumFractionDigits = 0,
        minimumFractionDigits = 0,
        exact = true,
    ).filter { it != '0' }.trim()

    val groupedWhole = if (whole.isEmpty()) "" else numberFormat(
        context,
        BigDecimal(whole),
        currency,
        maximumFractionDigits = 0,
        minimumFractionDigits = 0,
        exact = true,
    ).replace(currSymbol, "").trim()

    val output = if (input.text.isEmpty()) {
        ""
    } else {
        fixed.first + groupedWhole +
            (if (hasDot) floatDivider else "") + fraction + fixed.third
    }

    val offsetTranslator = object : OffsetMapping {
        override fun originalToTransformed(offset: Int): Int {
            val shift = calcShift(input.text.replace(".", floatDivider), output, offset)

            return (offset + shift).coerceIn(0, output.length)
        }

        override fun transformedToOriginal(offset: Int): Int {
            val shift = calcShift(input.text.replace(".", floatDivider), output, offset)

            return (offset - shift).coerceIn(0, input.length)
        }
    }

    if (input.text.isEmpty()) {
        return TransformedText(
            getAnnotatedString(
                output,
                listOf(),
                listOf(),
            ),
            offsetTranslator,
        )
    }

    val hintParts = mutableListOf<Pair<Int, Int>>()
    if (fixed.first.isNotEmpty()) hintParts.add(Pair(0, fixed.first.length))
    if (fixed.third.isNotEmpty()) {
        hintParts.add(Pair(output.length - fixed.third.length, output.length))
    }

    return TransformedText(
        getAnnotatedString(
            output,
            hintParts,
            hintColor,
        ),
        offsetTranslator,
    )
}

fun visualTransformationAsCurrency(
    context: Context,
    currency: ExtendCurrency,
    hintColor: Color,
    maxFractionDigits: Int = currency.maxFractionDigits(),
): ((input: AnnotatedString) -> TransformedText) {
    return {
        visualTransformationAsCurrency(context, it, currency, hintColor, maxFractionDigits)
    }
}

fun isNumber(char: Char): Boolean {
    return try {
        char.toString().toInt(); true
    } catch (e: Exception) {
        false
    }
}

fun Triple<String, String, String>.join(third: Boolean = true): String =
    this.first + this.second + if (third) this.third else ""

fun fixedNumberString(
    input: String,
    maxFractionDigits: Int = DEFAULT_FRACTION_DIGITS,
): String {
    val fractionLimit = maxFractionDigits.coerceAtLeast(0)
    val dotExist = input.contains(".")
    val before = input.substringBefore(".")
    val after = input.substringAfter(".", "")

    var addZero = false
    var beforeFiltered = before
        .replace("\\D".toRegex(), "")
        .trimStart { addZero = addZero || it == '0'; it == '0' }
        .take(AmountLimits.MAX_WHOLE_DIGITS)

    if (addZero) beforeFiltered = "0$beforeFiltered"
    addZero = false

    var afterFiltered = after
        .replace("\\D".toRegex(), "")
        .trimEnd { addZero = addZero || it == '0'; it == '0' }

    if (addZero && afterFiltered.isEmpty()) afterFiltered = "${afterFiltered}0"

    if (afterFiltered.length > fractionLimit) {
        afterFiltered = afterFiltered.dropLast(afterFiltered.length - fractionLimit)
    }

    if (beforeFiltered.isEmpty() && afterFiltered.isEmpty()) return ""

    if (fractionLimit == 0) return beforeFiltered

    if (afterFiltered.isEmpty() && !dotExist) return beforeFiltered

    return "$beforeFiltered.$afterFiltered"
}

fun tryConvertStringToNumber(
    input: String,
    maxFractionDigits: Int = DEFAULT_FRACTION_DIGITS,
): Triple<String, String, String> {
    val fractionLimit = maxFractionDigits.coerceAtLeast(0)
    val afterDot = input.dropWhile { it != '.' }
    val beforeDot = input.substring(0, input.length - afterDot.length)

    val start = beforeDot
        .filter { isNumber(it) }
        .dropWhile { it == '0' }
        .take(AmountLimits.MAX_WHOLE_DIGITS)
    val hintStart = if (start.isEmpty()) "0" else ""
    val end = afterDot.filter { isNumber(it) }
    val fraction = end.substring(0, min(fractionLimit, end.length))
    var hintEnd = ""
    if (fractionLimit > 0 && end.isEmpty() && input.lastOrNull() == '.') {
        hintEnd = "0"
    }
    val middle = if (fractionLimit > 0 && (fraction.isNotEmpty() || input.lastOrNull() == '.')) {
        "."
    } else {
        ""
    }

    return Triple(
        hintStart,
        "$start$middle$fraction",
        hintEnd,
    )
}

@Preview
@Composable
fun Preview() {
    val context = LocalContext.current

    Column {
        Text(
            text = visualTransformationAsCurrency(
                context,
                getAnnotatedString("0", Pair(0, 1), Color.Green),
                currency = ExtendCurrency.none(),
                Color.Green,
            ).text
        )
        Text(
            text = visualTransformationAsCurrency(
                context,
                getAnnotatedString("0", Pair(0, 4), Color.Green),
                currency = ExtendCurrency.getInstance("EUR"),
                Color.Green,
            ).text
        )
        Text(
            text = visualTransformationAsCurrency(
                context,
                getAnnotatedString("0", Pair(0, 4), Color.Green),
                currency = ExtendCurrency.getInstance("RUB"),
                Color.Green,
            ).text
        )
        Text(
            text = visualTransformationAsCurrency(
                context,
                getAnnotatedString("", Pair(0, 4), Color.Green),
                currency = ExtendCurrency.none(),
                Color.Green,
            ).text
        )
        Text(
            text = visualTransformationAsCurrency(
                context,
                getAnnotatedString("", Pair(0, 4), Color.Green),
                currency = ExtendCurrency.getInstance("EUR"),
                Color.Green,
            ).text
        )
        Text(
            text = visualTransformationAsCurrency(
                context,
                getAnnotatedString("", Pair(0, 4), Color.Green),
                currency = ExtendCurrency.getInstance("RUB"),
                Color.Green,
            ).text
        )
    }
}