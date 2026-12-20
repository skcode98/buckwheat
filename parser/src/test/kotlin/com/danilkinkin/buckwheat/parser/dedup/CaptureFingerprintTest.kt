package com.danilkinkin.buckwheat.parser.dedup

import com.danilkinkin.buckwheat.parser.MoneyDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class CaptureFingerprintTest {

    private val salt = ByteArray(32) { it.toByte() }

    @Test
    fun normalizationIgnoresCaseAndWhitespace() {
        assertEquals(
            CaptureFingerprint.bodyFingerprint(salt, "Rs.500  debited"),
            CaptureFingerprint.bodyFingerprint(salt, "  RS.500\n DEBITED "),
        )
    }

    @Test
    fun changedTextOrSaltChangesFingerprint() {
        assertNotEquals(
            CaptureFingerprint.bodyFingerprint(salt, "Rs.500 debited"),
            CaptureFingerprint.bodyFingerprint(salt, "Rs.600 debited"),
        )
        assertNotEquals(
            CaptureFingerprint.bodyFingerprint(salt, "Rs.500 debited"),
            CaptureFingerprint.bodyFingerprint(ByteArray(32) { 7 }, "Rs.500 debited"),
        )
    }

    @Test
    fun missingSaltYieldsNull() {
        assertNull(CaptureFingerprint.bodyFingerprint(ByteArray(0), "Rs.500 debited"))
    }

    @Test
    fun stableKeyHasNoTimestampAndIsCaseInsensitiveForMerchant() {
        val a = CaptureFingerprint.stableDedupKey(
            "com.bank", BigDecimal("500.00"), MoneyDirection.SPENT, "Swiggy", "abcd",
        )
        val b = CaptureFingerprint.stableDedupKey(
            "com.bank", BigDecimal("500.00"), MoneyDirection.SPENT, "SWIGGY", "abcd",
        )
        assertEquals(a, b)
        assertNotEquals(
            a,
            CaptureFingerprint.stableDedupKey(
                "com.bank", BigDecimal("500.00"), MoneyDirection.INCOME, "Swiggy", "abcd",
            ),
        )
    }
}
