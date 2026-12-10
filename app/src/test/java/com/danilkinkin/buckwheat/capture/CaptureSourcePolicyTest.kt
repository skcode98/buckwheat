package com.danilkinkin.buckwheat.capture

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
}
