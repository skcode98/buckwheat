package com.danilkinkin.buckwheat.util

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.di.roundValuesStoreKey
import com.danilkinkin.buckwheat.di.blurRecentsAmountsStoreKey
import com.danilkinkin.buckwheat.settingsDataStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class NumberFormatTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val currency = ExtendCurrency.none()

    @Before
    fun setUp() {
        // Only settings integration cases need the app's asynchronous collectors.
        if (context is com.danilkinkin.buckwheat.Application) {
            setPrivacy(false)
        } else {
            NumberDisplayConfig.maskAmounts = false
            NumberDisplayConfig.roundValues = false
        }
    }

    @After
    fun tearDown() {
        if (context is com.danilkinkin.buckwheat.Application) runBlocking {
            context.settingsDataStore.edit {
                it.remove(roundValuesStoreKey)
                it.remove(blurRecentsAmountsStoreKey)
            }
        }
        NumberDisplayConfig.roundValues = false
        NumberDisplayConfig.maskAmounts = false
    }

    // The Application (Application.kt) syncs NumberDisplayConfig.roundValues from the
    // settings DataStore on a background scope, so a direct flag write can be clobbered
    // by that collector's initial false emission. Drive the flag through the real
    // DataStore instead and wait for the collector to apply it, making the test
    // deterministic.
    private fun setRoundValuesViaStore(enabled: Boolean) {
        runBlocking { context.settingsDataStore.edit { it[roundValuesStoreKey] = enabled } }

        val deadline = System.currentTimeMillis() + 5_000
        while (NumberDisplayConfig.roundValues != enabled && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertEquals(enabled, NumberDisplayConfig.roundValues)
    }

    private fun expected(value: BigDecimal, maxFraction: Int, minFraction: Int): String {
        val formatter = NumberFormat.getNumberInstance(Locale.getDefault())
        formatter.maximumFractionDigits = maxFraction
        formatter.minimumFractionDigits = minFraction
        return formatter.format(value) + " "
    }

    private fun expectedShorthand(value: BigDecimal, shorthandRes: Int): String =
        expected(value, 2, 0) + context.getString(shorthandRes)

    private fun setPrivacy(enabled: Boolean) {
        runBlocking { context.settingsDataStore.edit { it[blurRecentsAmountsStoreKey] = enabled } }
        val deadline = System.currentTimeMillis() + 5_000
        while (NumberDisplayConfig.maskAmounts != enabled && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertEquals(enabled, NumberDisplayConfig.maskAmounts)
    }

    @Test
    @Config(application = com.danilkinkin.buckwheat.Application::class)
    fun privacyMasksExactConfirmationsAndDisplayAmounts() {
        assertTrue(context is com.danilkinkin.buckwheat.Application)
        val value = BigDecimal("1234.56")
        setPrivacy(true)
        assertEquals(AMOUNT_MASK, numberFormat(context, value, currency))
        assertEquals(AMOUNT_MASK, NumberDisplayConfig.displayAmount("1234.56 INR"))
        assertEquals(AMOUNT_MASK, numberFormat(context, value, currency, exact = true))
        assertEquals(expected(value, 2, 0), numberFormat(context, value, currency, mask = false))
        setPrivacy(false)
        assertEquals(expected(value, 2, 0), numberFormat(context, value, currency))
    }

    @Test
    fun showsFractionalDigitsByDefault() {
        assertEquals(
            expected(BigDecimal("1234.50"), 2, 0),
            numberFormat(context, BigDecimal("1234.50"), currency),
        )
    }

    @Test
    @Config(application = com.danilkinkin.buckwheat.Application::class)
    fun roundsToWholeWhenRoundValuesEnabled() {
        assertTrue(context is com.danilkinkin.buckwheat.Application)
        setRoundValuesViaStore(true)

        assertEquals(
            expected(BigDecimal("1234.50"), 0, 0),
            numberFormat(context, BigDecimal("1234.50"), currency),
        )
    }

    @Test
    fun forceShowAfterDotIgnoresRoundValues() {
        NumberDisplayConfig.roundValues = true

        assertEquals(
            expected(BigDecimal("1234.50"), 5, 1),
            numberFormat(context, BigDecimal("1234.50"), currency, forceShowAfterDot = true),
        )
    }

    @Test
    fun applyRoundValuesFalseKeepsDecimals() {
        NumberDisplayConfig.roundValues = true

        assertEquals(
            expected(BigDecimal("1234.50"), 2, 1),
            numberFormat(
                context,
                BigDecimal("1234.50"),
                currency,
                maximumFractionDigits = 2,
                minimumFractionDigits = 1,
                applyRoundValues = false,
            ),
        )
    }

    @Test
    fun abbreviatesThousandWhenTrimmingDecimals() {
        assertEquals(
            expectedShorthand(BigDecimal("150"), R.string.thousand_numerical_shorthand),
            numberFormat(context, BigDecimal("150000"), currency, trimDecimalPlaces = true),
        )
    }

    @Test
    fun abbreviatesNegativeThousandWhenTrimmingDecimals() {
        assertEquals(
            expectedShorthand(BigDecimal("-150"), R.string.thousand_numerical_shorthand),
            numberFormat(context, BigDecimal("-150000"), currency, trimDecimalPlaces = true),
        )
    }

    @Test
    fun abbreviatesMillionWhenTrimmingDecimals() {
        assertEquals(
            expectedShorthand(BigDecimal("2.5"), R.string.million_numerical_shorthand),
            numberFormat(context, BigDecimal("2500000.00"), currency, trimDecimalPlaces = true),
        )
    }

    @Test
    fun abbreviatesNegativeMillionWhenTrimmingDecimals() {
        assertEquals(
            expectedShorthand(BigDecimal("-2.5"), R.string.million_numerical_shorthand),
            numberFormat(context, BigDecimal("-2500000.00"), currency, trimDecimalPlaces = true),
        )
    }

    @Test
    fun abbreviatesBillionWhenTrimmingDecimals() {
        assertEquals(
            expectedShorthand(BigDecimal("1.5"), R.string.billion_numerical_shorthand),
            numberFormat(context, BigDecimal("1500000000.00"), currency, trimDecimalPlaces = true),
        )
    }

    @Test
    fun abbreviatesNegativeBillionWhenTrimmingDecimals() {
        assertEquals(
            expectedShorthand(BigDecimal("-1.5"), R.string.billion_numerical_shorthand),
            numberFormat(context, BigDecimal("-1500000000.00"), currency, trimDecimalPlaces = true),
        )
    }

    @Test
    fun abbreviatesTrillionWhenTrimmingDecimals() {
        assertEquals(
            expectedShorthand(BigDecimal("1.5"), R.string.trillion_numerical_shorthand),
            numberFormat(context, BigDecimal("1500000000000.00"), currency, trimDecimalPlaces = true),
        )
    }

    @Test
    fun abbreviatesNegativeTrillionWhenTrimmingDecimals() {
        assertEquals(
            expectedShorthand(BigDecimal("-1.5"), R.string.trillion_numerical_shorthand),
            numberFormat(context, BigDecimal("-1500000000000.00"), currency, trimDecimalPlaces = true),
        )
    }

    @Test
    fun integerAmountsKeepFractionWhenAbbreviated() {
        assertEquals(expectedShorthand(BigDecimal("2.5"), R.string.million_numerical_shorthand),
            numberFormat(context, BigDecimal("2500000"), currency, trimDecimalPlaces = true))
        assertEquals(expectedShorthand(BigDecimal("100"), R.string.trillion_numerical_shorthand),
            numberFormat(context, BigDecimal("100000000000000"), currency, trimDecimalPlaces = true))
    }

    @Test
    fun showsOverflowPrefixBeyondHundredTrillionWhenTrimmingDecimals() {
        assertEquals(
            "> " + expectedShorthand(BigDecimal("100"), R.string.trillion_numerical_shorthand),
            numberFormat(context, BigDecimal("150000000000000"), currency, trimDecimalPlaces = true),
        )
    }

    @Test
    fun showsOverflowPrefixBeyondNegativeHundredTrillionWhenTrimmingDecimals() {
        assertEquals(
            "< " + expectedShorthand(BigDecimal("-100"), R.string.trillion_numerical_shorthand),
            numberFormat(context, BigDecimal("-150000000000000"), currency, trimDecimalPlaces = true),
        )
    }

    @Test
    fun maxFractionDigitsFollowsCurrency() {
        assertEquals(0, ExtendCurrency.getInstance("JPY").maxFractionDigits())
        assertEquals(2, ExtendCurrency.getInstance("USD").maxFractionDigits())
        assertEquals(3, ExtendCurrency.getInstance("KWD").maxFractionDigits())
        assertEquals(2, ExtendCurrency.getInstance("CUSTOM").maxFractionDigits())
        assertEquals(2, ExtendCurrency.none().maxFractionDigits())
    }

    @Test
    fun tryConvertKeepsTwoFractionDigitsByDefault() {
        assertEquals(Triple("", "12.34", ""), tryConvertStringToNumber("12.3456"))
    }

    @Test
    fun tryConvertUsesCurrencyFractionDigits() {
        assertEquals(Triple("", "12.345", ""), tryConvertStringToNumber("12.3456", 3))
        assertEquals(Triple("", "12", ""), tryConvertStringToNumber("12.3456", 0))
        assertEquals(
            "12",
            tryConvertStringToNumber("12.345", ExtendCurrency.getInstance("JPY").maxFractionDigits()).second,
        )
        assertEquals(
            "12.345",
            tryConvertStringToNumber("12.3456", ExtendCurrency.getInstance("KWD").maxFractionDigits()).second,
        )
    }

    @Test
    fun tryConvertDropsLeadingZeros() {
        assertEquals(Triple("", "12.5", ""), tryConvertStringToNumber("00012.5"))
    }

    @Test
    fun tryConvertCapsWholePartAtTwelveDigits() {
        assertEquals("123456789012", tryConvertStringToNumber("1234567890123").second)
    }

    @Test
    fun tryConvertKeepsFirstDotOnly() {
        assertEquals(Triple("", "1.23", ""), tryConvertStringToNumber("1.2.3"))
    }

    @Test
    fun tryConvertKeepsTrailingDotHint() {
        assertEquals(Triple("", "1.", "0"), tryConvertStringToNumber("1."))
        assertEquals(Triple("", "1", ""), tryConvertStringToNumber("1.", 0))
    }

    @Test
    fun fixedNumberStringUsesCurrencyFractionDigits() {
        assertEquals("12.34", fixedNumberString("12.3456"))
        assertEquals("12.345", fixedNumberString("12.3456", 3))
        assertEquals("12", fixedNumberString("12.3456", 0))
    }

    @Test
    fun fixedNumberStringCapsWholePartAtTwelveDigits() {
        assertEquals("123456789012", fixedNumberString("1234567890123"))
    }

    @Test
    fun fixedNumberStringKeepsFirstDotOnly() {
        assertEquals("12.34", fixedNumberString("12.34.56"))
    }

    @Test
    fun visualTransformationUsesCurrencyFractionDigits() {
        val divider = getFloatDivider()

        val kwd = visualTransformationAsCurrency(context, ExtendCurrency.getInstance("KWD"), Color.Green)
        assertEquals("0${divider}123", kwd(AnnotatedString("0.1234")).text.text)

        val jpy = visualTransformationAsCurrency(context, ExtendCurrency.getInstance("JPY"), Color.Green)
        val jpyText = jpy(AnnotatedString("12.5")).text.text
        assertTrue(jpyText.isNotEmpty())
        assertFalse(jpyText.contains(divider))
    }
}
