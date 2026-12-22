package com.danilkinkin.buckwheat.di

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import org.junit.Assert.assertEquals
import org.junit.Test

// Pure JVM tests for the amount-masking preference gate: default off and tolerant parse.
class BlurAmountsPreferenceTest {

    @Test
    fun defaultsToOffWhenUnset() {
        assertEquals(false, blurRecentsAmounts(preferencesOf()))
    }

    @Test
    fun respectsExplicitTrue() {
        assertEquals(true, blurRecentsAmounts(preferencesOf(blurRecentsAmountsStoreKey to true)))
    }

    @Test
    fun respectsExplicitFalse() {
        assertEquals(false, blurRecentsAmounts(preferencesOf(blurRecentsAmountsStoreKey to false)))
    }

    @Test
    fun unrelatedKeysDoNotAffectTheSetting() {
        val prefs = preferencesOf(
            booleanPreferencesKey("unrelated") to true,
            blurRecentsAmountsStoreKey to true,
            booleanPreferencesKey("another") to false,
        )
        assertEquals(true, blurRecentsAmounts(prefs))
    }
}
