package com.danilkinkin.buckwheat.util

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.di.roundValuesStoreKey
import com.danilkinkin.buckwheat.settingsDataStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NumberFormatTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val currency = ExtendCurrency.none()

    @Before
    fun setUp() {
        NumberDisplayConfig.roundValues = false
    }

    @After
    fun tearDown() {
        runBlocking { context.settingsDataStore.edit { it.remove(roundValuesStoreKey) } }
        NumberDisplayConfig.roundValues = false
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
    }

    private fun expected(value: BigDecimal, maxFraction: Int, minFraction: Int): String {
        val formatter = NumberFormat.getNumberInstance(Locale.getDefault())
        formatter.maximumFractionDigits = maxFraction
        formatter.minimumFractionDigits = minFraction
        return formatter.format(value) + " "
    }

    private fun expectedShorthand(value: BigDecimal, shorthandRes: Int): String =
        expected(value, 2, 0) + context.getString(shorthandRes)

    @Test
    fun showsFractionalDigitsByDefault() {
        assertEquals(
            expected(BigDecimal("1234.50"), 2, 0),
            numberFormat(context, BigDecimal("1234.50"), currency),
        )
    }

    @Test
    fun roundsToWholeWhenRoundValuesEnabled() {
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
    fun showsOverflowPrefixBeyondHundredTrillionWhenTrimmingDecimals() {
        assertEquals(
            "> " + expectedShorthand(BigDecimal("100"), R.string.trillion_numerical_shorthand),
            numberFormat(context, BigDecimal("150000000000000"), currency, trimDecimalPlaces = true),
        )
    }

    @Test
    fun showsOverflowPrefixBeyondNegativeHundredTrillionWhenTrimmingDecimals() {
        assertEquals(
            "> " + expectedShorthand(BigDecimal("-100"), R.string.trillion_numerical_shorthand),
            numberFormat(context, BigDecimal("-150000000000000"), currency, trimDecimalPlaces = true),
        )
    }
}
