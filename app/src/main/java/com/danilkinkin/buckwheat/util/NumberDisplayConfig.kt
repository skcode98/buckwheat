package com.danilkinkin.buckwheat.util

// Cached copies of display-only settings so the synchronous, context-free
// `numberFormat()` helper can render without reading DataStore.
// Kept in sync with the settings DataStore by the Application.
object NumberDisplayConfig {
    @Volatile
    var roundValues: Boolean = false

    @Volatile
    var moneyFormat: MoneyFormatConfig = MoneyFormatConfig()
}
