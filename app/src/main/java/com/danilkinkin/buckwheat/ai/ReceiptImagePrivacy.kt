package com.danilkinkin.buckwheat.ai

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey

// Receipt images sent to cloud AI (Gemini / HomAIe) can be masked down to the
// price rows. Off by default so item names, totals and dates stay readable;
// the user can turn masking back on in AI settings.
val maskReceiptImagesStoreKey = booleanPreferencesKey("maskReceiptImages")

fun maskReceiptImages(prefs: Preferences): Boolean =
    prefs[maskReceiptImagesStoreKey] ?: false
