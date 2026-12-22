package com.danilkinkin.buckwheat.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

// Pure JVM tests for the central money display formatter: grouping, rounding,
// compact units and the default config. No Android context is involved.
class MoneyFormatTest {
    private val us = Locale.US
    private val germany = Locale.GERMANY

    private fun unitLabel(unit: CompactUnit): String = when (unit) {
        CompactUnit.NONE -> ""
        CompactUnit.THOUSAND -> "K"
        CompactUnit.LAKH -> "L"
        CompactUnit.CRORE -> "Cr"
        CompactUnit.MILLION -> "M"
        CompactUnit.BILLION -> "B"
        CompactUnit.TRILLION -> "T"
    }

    private fun assertValue(expected: String, actual: BigDecimal) {
        assertEquals(0, actual.compareTo(BigDecimal(expected)))
    }

    // ── Defaults ────────────────────────────────────────────────────────────────

    @Test
    fun defaultConfigKeepsLegacyDisplay() {
        val config = MoneyFormatConfig()
        assertEquals(MoneyAmountStyle.FULL, config.style)
        assertNull(config.decimals)
        assertNull(config.grouping)
        assertNull(config.symbolPosition)
    }

    @Test
    fun defaultGroupingFollowsLocaleSample() {
        assertEquals(MoneyGrouping.WESTERN, defaultMoneyGrouping(us))
        assertEquals(MoneyGrouping.INDIAN, groupingFromFormattedSample("12,34,567"))
        assertEquals(MoneyGrouping.INDIAN, groupingFromFormattedSample("1,23,456"))
        assertEquals(MoneyGrouping.WESTERN, groupingFromFormattedSample("1,234,567"))
        assertEquals(MoneyGrouping.WESTERN, groupingFromFormattedSample("1.234.567"))
        assertEquals(MoneyGrouping.WESTERN, groupingFromFormattedSample("1234567"))
        // Non-ASCII digits are still recognised as groups.
        assertEquals(MoneyGrouping.INDIAN, groupingFromFormattedSample("١٢,٣٤,٥٦٧"))
    }

    @Test
    fun defaultSymbolPositionFollowsLocale() {
        assertEquals(CurrencySymbolPosition.BEFORE, defaultCurrencySymbolPosition(us, "USD"))
        assertEquals(CurrencySymbolPosition.AFTER, defaultCurrencySymbolPosition(germany, "EUR"))
    }

    @Test
    fun effectiveGroupingFallsBackToLocale() {
        assertEquals(MoneyGrouping.WESTERN, effectiveMoneyGrouping(null, us))
        assertEquals(MoneyGrouping.INDIAN, effectiveMoneyGrouping(MoneyGrouping.INDIAN, us))
    }

    // ── Storage parsing ────────────────────────────────────────────────────────

    @Test
    fun parsesStoredValues() {
        assertEquals(
            MoneyFormatConfig(
                style = MoneyAmountStyle.COMPACT,
                decimals = MoneyDecimals.HIDDEN,
                grouping = MoneyGrouping.INDIAN,
                symbolPosition = CurrencySymbolPosition.AFTER,
            ),
            parseMoneyFormatConfig("COMPACT", "HIDDEN", "INDIAN", "AFTER"),
        )
    }

    @Test
    fun missingOrUnknownStoredValuesFallBackToDefaults() {
        assertEquals(MoneyFormatConfig(), parseMoneyFormatConfig(null, null, null, null))
        assertEquals(MoneyFormatConfig(), parseMoneyFormatConfig("nope", "nope", "nope", "nope"))
    }

    // ── Decimals precedence ───────────────────────────────────────────────────

    @Test
    fun decimalsPrecedenceIsExactThenExplicitThenRoundValues() {
        assertTrue(isMoneyDecimalsHidden(MoneyFormatConfig(decimals = MoneyDecimals.HIDDEN), roundValues = false))
        assertFalse(isMoneyDecimalsHidden(MoneyFormatConfig(decimals = MoneyDecimals.SHOWN), roundValues = true))
        assertTrue(isMoneyDecimalsHidden(MoneyFormatConfig(), roundValues = true))
        assertFalse(isMoneyDecimalsHidden(MoneyFormatConfig(), roundValues = false))
        // Exact surfaces (amount entry, confirmations) never hide digits.
        assertFalse(isMoneyDecimalsHidden(MoneyFormatConfig(decimals = MoneyDecimals.HIDDEN), roundValues = true, exact = true))
        // Live-typed input keeps its decimals even with Round values on.
        assertFalse(isMoneyDecimalsHidden(MoneyFormatConfig(), roundValues = true, forceShowAfterDot = true))
    }

    // ── Grouping ──────────────────────────────────────────────────────────────

    @Test
    fun westernGroupingUsesThousands() {
        assertEquals("1,234,567", formatMoneyNumber(BigDecimal("1234567"), MoneyGrouping.WESTERN, us, 0, 0))
        assertEquals("1,234", formatMoneyNumber(BigDecimal("1234"), MoneyGrouping.WESTERN, us, 0, 0))
        assertEquals("123", formatMoneyNumber(BigDecimal("123"), MoneyGrouping.WESTERN, us, 0, 0))
    }

    @Test
    fun indianGroupingUsesLakhAndCrore() {
        assertEquals("1,23,456", formatMoneyNumber(BigDecimal("123456"), MoneyGrouping.INDIAN, us, 0, 0))
        assertEquals("12,34,567", formatMoneyNumber(BigDecimal("1234567"), MoneyGrouping.INDIAN, us, 0, 0))
        assertEquals("1,23,45,678", formatMoneyNumber(BigDecimal("12345678"), MoneyGrouping.INDIAN, us, 0, 0))
        assertEquals("1,25,00,000", formatMoneyNumber(BigDecimal("12500000"), MoneyGrouping.INDIAN, us, 0, 0))
    }

    @Test
    fun groupingKeepsSignAndUsesLocaleSeparators() {
        assertEquals("-1,23,456", formatMoneyNumber(BigDecimal("-123456"), MoneyGrouping.INDIAN, us, 0, 0))
        assertEquals("1.234.567", formatMoneyNumber(BigDecimal("1234567"), MoneyGrouping.WESTERN, germany, 0, 0))
        assertEquals("1.234,50", formatMoneyNumber(BigDecimal("1234.5"), MoneyGrouping.WESTERN, germany, 2, 2))
    }

    @Test
    fun groupDigitsHandlesShortAndLongParts() {
        assertEquals("999", groupDigits("999", MoneyGrouping.INDIAN, ','))
        assertEquals("1,234", groupDigits("1234", MoneyGrouping.INDIAN, ','))
        assertEquals("12,345", groupDigits("12345", MoneyGrouping.INDIAN, ','))
        assertEquals("1,234,567,890", groupDigits("1234567890", MoneyGrouping.WESTERN, ','))
        assertEquals("1,23,45,67,890", groupDigits("1234567890", MoneyGrouping.INDIAN, ','))
    }

    // ── Rounding and fraction digits ─────────────────────────────────────────

    @Test
    fun fractionDigitsAreHonoured() {
        assertEquals("1,234.5", formatMoneyNumber(BigDecimal("1234.5"), MoneyGrouping.WESTERN, us, 0, 1))
        assertEquals("1,234.50", formatMoneyNumber(BigDecimal("1234.5"), MoneyGrouping.WESTERN, us, 2, 2))
        assertEquals("1,234", formatMoneyNumber(BigDecimal("1234.5"), MoneyGrouping.WESTERN, us, 0, 0))
        assertEquals("1,234", formatMoneyNumber(BigDecimal("1234"), MoneyGrouping.WESTERN, us, 0, 2))
    }

    @Test
    fun roundingIsHalfEven() {
        // Exact ties round to the even digit.
        assertEquals("1,234.56", formatMoneyNumber(BigDecimal("1234.565"), MoneyGrouping.WESTERN, us, 0, 2))
        assertEquals("1,234.56", formatMoneyNumber(BigDecimal("1234.555"), MoneyGrouping.WESTERN, us, 0, 2))
        assertEquals("1,234.58", formatMoneyNumber(BigDecimal("1234.575"), MoneyGrouping.WESTERN, us, 0, 2))
        assertEquals("1,234", formatMoneyNumber(BigDecimal("1234.5"), MoneyGrouping.WESTERN, us, 0, 0))
        assertEquals("1,236", formatMoneyNumber(BigDecimal("1235.5"), MoneyGrouping.WESTERN, us, 0, 0))
    }

    // ── Symbol position ───────────────────────────────────────────────────────

    @Test
    fun symbolPositionWrapsTheNumber() {
        assertEquals("\$1,234.50", formatMoneyWithSymbol("1,234.50", "$", CurrencySymbolPosition.BEFORE))
        assertEquals("1,234.50 $", formatMoneyWithSymbol("1,234.50", "$", CurrencySymbolPosition.AFTER))
        assertEquals("1,234.50", formatMoneyWithSymbol("1,234.50", "", CurrencySymbolPosition.AFTER))
    }

    // ── Compact units ─────────────────────────────────────────────────────────

    @Test
    fun westernCompactThresholds() {
        assertEquals(CompactUnit.NONE, compactAmount(BigDecimal("999"), MoneyGrouping.WESTERN).unit)
        assertEquals(CompactUnit.THOUSAND, compactAmount(BigDecimal("1000"), MoneyGrouping.WESTERN).unit)
        assertEquals(CompactUnit.THOUSAND, compactAmount(BigDecimal("999999"), MoneyGrouping.WESTERN).unit)
        assertEquals(CompactUnit.MILLION, compactAmount(BigDecimal("1000000"), MoneyGrouping.WESTERN).unit)
        assertEquals(CompactUnit.BILLION, compactAmount(BigDecimal("1000000000"), MoneyGrouping.WESTERN).unit)
        assertEquals(CompactUnit.TRILLION, compactAmount(BigDecimal("1000000000000"), MoneyGrouping.WESTERN).unit)
    }

    @Test
    fun indianCompactThresholds() {
        assertEquals(CompactUnit.NONE, compactAmount(BigDecimal("999"), MoneyGrouping.INDIAN).unit)
        assertEquals(CompactUnit.THOUSAND, compactAmount(BigDecimal("1000"), MoneyGrouping.INDIAN).unit)
        assertEquals(CompactUnit.THOUSAND, compactAmount(BigDecimal("99999"), MoneyGrouping.INDIAN).unit)
        assertEquals(CompactUnit.LAKH, compactAmount(BigDecimal("100000"), MoneyGrouping.INDIAN).unit)
        assertEquals(CompactUnit.LAKH, compactAmount(BigDecimal("9999999"), MoneyGrouping.INDIAN).unit)
        assertEquals(CompactUnit.CRORE, compactAmount(BigDecimal("10000000"), MoneyGrouping.INDIAN).unit)
    }

    @Test
    fun compactScalesValueExactly() {
        assertValue("1.5", compactAmount(BigDecimal("1500"), MoneyGrouping.WESTERN).value)
        assertValue("2.5", compactAmount(BigDecimal("2500000"), MoneyGrouping.WESTERN).value)
        assertValue("-2.5", compactAmount(BigDecimal("-2500000"), MoneyGrouping.WESTERN).value)
        assertValue("12.5", compactAmount(BigDecimal("1250000"), MoneyGrouping.INDIAN).value)
        assertValue("1.25", compactAmount(BigDecimal("12500000"), MoneyGrouping.INDIAN).value)
    }

    @Test
    fun compactTextUsesGroupingSpecificUnits() {
        assertEquals("1.2 K", formatCompact(BigDecimal("1250"), MoneyGrouping.WESTERN, us, 1, ::unitLabel))
        assertEquals("1.4 K", formatCompact(BigDecimal("1350"), MoneyGrouping.WESTERN, us, 1, ::unitLabel))
        assertEquals("2.5 M", formatCompact(BigDecimal("2500000"), MoneyGrouping.WESTERN, us, 1, ::unitLabel))
        assertEquals("12.5 L", formatCompact(BigDecimal("1250000"), MoneyGrouping.INDIAN, us, 1, ::unitLabel))
        assertEquals("1.2 Cr", formatCompact(BigDecimal("12500000"), MoneyGrouping.INDIAN, us, 1, ::unitLabel))
    }

    @Test
    fun compactKeepsSmallValuesAndSigns() {
        assertEquals("999", formatCompact(BigDecimal("999"), MoneyGrouping.WESTERN, us, 1, ::unitLabel))
        assertEquals("-1.5 K", formatCompact(BigDecimal("-1500"), MoneyGrouping.WESTERN, us, 1, ::unitLabel))
        assertEquals("0", formatCompact(BigDecimal.ZERO, MoneyGrouping.INDIAN, us, 1, ::unitLabel))
    }

    @Test
    fun compactRoundingIsHalfEven() {
        assertEquals("2 K", formatCompact(BigDecimal("2500"), MoneyGrouping.WESTERN, us, 0, ::unitLabel))
        assertEquals("4 K", formatCompact(BigDecimal("3500"), MoneyGrouping.WESTERN, us, 0, ::unitLabel))
        assertEquals("1 K", formatCompact(BigDecimal("1250"), MoneyGrouping.WESTERN, us, 0, ::unitLabel))
    }

    // ── Full matrix spot checks ──────────────────────────────────────────────

    @Test
    fun matrixCombinesGroupingRoundingAndSymbol() {
        fun render(value: String, grouping: MoneyGrouping, position: CurrencySymbolPosition, max: Int): String =
            formatMoneyWithSymbol(
                formatMoneyNumber(BigDecimal(value), grouping, us, 0, max),
                "$",
                position,
            )

        assertEquals("\$1,23,456.79", render("123456.789", MoneyGrouping.INDIAN, CurrencySymbolPosition.BEFORE, 2))
        assertEquals("1,234,567.89 $", render("1234567.891", MoneyGrouping.WESTERN, CurrencySymbolPosition.AFTER, 2))
        assertEquals("\$12,34,568", render("1234567.5", MoneyGrouping.INDIAN, CurrencySymbolPosition.BEFORE, 0))
        assertEquals(
            "\$12.5 L",
            formatMoneyWithSymbol(
                formatCompact(BigDecimal("1250000"), MoneyGrouping.INDIAN, us, 1, ::unitLabel),
                "$",
                CurrencySymbolPosition.BEFORE,
            ),
        )
        assertEquals(
            "12.5 L $",
            formatMoneyWithSymbol(
                formatCompact(BigDecimal("1250000"), MoneyGrouping.INDIAN, us, 1, ::unitLabel),
                "$",
                CurrencySymbolPosition.AFTER,
            ),
        )
    }
}
