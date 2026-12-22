package com.danilkinkin.buckwheat.ai

import androidx.datastore.preferences.core.preferencesOf
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptImagePrivacyTest {

    @Test
    fun defaultsToUnmaskedWhenUnset() {
        assertFalse(maskReceiptImages(preferencesOf()))
    }

    @Test
    fun respectsExplicitTrue() {
        assertTrue(maskReceiptImages(preferencesOf(maskReceiptImagesStoreKey to true)))
    }

    @Test
    fun respectsExplicitFalse() {
        assertFalse(maskReceiptImages(preferencesOf(maskReceiptImagesStoreKey to false)))
    }
}
