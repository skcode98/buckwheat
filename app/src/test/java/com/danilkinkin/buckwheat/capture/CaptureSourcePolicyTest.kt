package com.danilkinkin.buckwheat.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureSourcePolicyTest {
    @Test
    fun knownFinancePackagesAllowed() {
        assertTrue(CaptureSourcePolicy.isKnownFinanceSource("com.google.android.apps.nbu.paisa.user"))
        assertTrue(CaptureSourcePolicy.isKnownFinanceSource("com.phonepe.app"))
        assertTrue(CaptureSourcePolicy.isKnownFinanceSource("com.sbi.lotusintouch"))
    }

    @Test
    fun packageHintsAllowed() {
        assertTrue(CaptureSourcePolicy.isKnownFinanceSource("com.foo.mybank.app"))
        assertTrue(CaptureSourcePolicy.isKnownFinanceSource("com.example.upi.pay"))
    }

    @Test
    fun randomAppsRejected() {
        assertFalse(CaptureSourcePolicy.isKnownFinanceSource("com.whatsapp"))
        assertFalse(CaptureSourcePolicy.isKnownFinanceSource("com.instagram.android"))
        assertFalse(CaptureSourcePolicy.isKnownFinanceSource("sms:VM-HDFCBK"))
    }

    @Test
    fun displayAliasesAreReadableAndNeverGate() {
        assertEquals("Google Pay", CaptureSourcePolicy.displayAlias("com.google.android.apps.nbu.paisa.user"))
        assertEquals("PhonePe", CaptureSourcePolicy.displayAlias("com.phonepe.app"))
        assertEquals("SMS", CaptureSourcePolicy.displayAlias("sms:VM-HDFCBK"))
        // Unknown package: last segment, not a rejection.
        assertEquals("wallet", CaptureSourcePolicy.displayAlias("com.example.wallet"))
        assertEquals("my wallet", CaptureSourcePolicy.displayAlias("com.example.my_wallet"))
    }
}
