package com.danilkinkin.buckwheat.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SecurePreferencesTest {
    @Test
    fun missingAndroidKeystoreCannotReturnAnUnprotectedKeyForStorage() {
        // Plain JVM unit tests have no Android Keystore provider.
        assertNull(SecurePreferences.encrypt("sample-key"))
        assertNull(SecurePreferences.encrypt("enc:also-user-input"))
    }

    @Test
    fun legacySettingsAreStillReadable() {
        assertEquals("old-key", SecurePreferences.decrypt("old-key"))
        assertEquals("", SecurePreferences.decrypt(null))
    }
}
