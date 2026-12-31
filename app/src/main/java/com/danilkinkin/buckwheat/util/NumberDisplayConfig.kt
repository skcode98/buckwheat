package com.danilkinkin.buckwheat.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// Cached copies of display-only settings so the synchronous, context-free
// `numberFormat()` helper can render without reading DataStore.
// Kept in sync with the settings DataStore by the Application.
object NumberDisplayConfig {
    var maskAmounts by mutableStateOf(false)

    fun displayAmount(text: String): String =
        if (maskAmounts) maskAmountText(text) else text

    var roundValues by mutableStateOf(false)

    var moneyFormat by mutableStateOf(MoneyFormatConfig())

    /** Optional DecimalFormat pattern from Tools extras; blank keeps locale-native formatting. */
    var customNumberFormat by mutableStateOf("")
}
