package com.danilkinkin.buckwheat.util

import org.junit.Assert.assertEquals
import org.junit.Test

// Pure JVM tests for the passive-list amount mask. No Android context is involved.
class AmountMaskTest {

    @Test
    fun keepsCurrencyPrefix() {
        assertEquals("₹••••••", maskAmountText("₹1,240.50"))
    }

    @Test
    fun maskDoesNotLeakMagnitudeOrDigitCount() {
        assertEquals(maskAmountText("₹5"), maskAmountText("₹12,34,567.89"))
        assertEquals("₹••••••", maskAmountText("₹5"))
    }

    @Test
    fun keepsSignAndOverflowMarker() {
        assertEquals("-₹••••••", maskAmountText("-₹500"))
        assertEquals("> ••••••", maskAmountText("> 1,000 "))
    }

    @Test
    fun masksAmountsWithoutSymbol() {
        assertEquals("••••••", maskAmountText("1,240"))
        assertEquals("••••••", maskAmountText("12.5 L "))
    }

    @Test
    fun blankInputStaysBlank() {
        assertEquals("", maskAmountText(""))
        assertEquals("   ", maskAmountText("   "))
    }

    @Test
    fun customMaskIsUsedAsIs() {
        assertEquals("₹███", maskAmountText("₹500", mask = "███"))
    }
}
