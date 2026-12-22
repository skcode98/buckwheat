package com.danilkinkin.buckwheat.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey

enum class Accent(val seed: Color?) {
    SYSTEM(null), WHEAT(colorSeed), FOREST(Color(0xFF00795C)),
    OCEAN(Color(0xFF225EC2)), PLUM(Color(0xFF864997)),
}

enum class AppFont { MANROPE, SYSTEM, SERIF }
enum class TextSize(val scale: Float) { SMALL(0.92f), DEFAULT(1f), LARGE(1.15f) }

// Keep keypad geometry, gesture anchors and minimum touch targets independent of reading density.
enum class LayoutSpacing(val gutter: Dp, val gap: Dp, val rowPadding: Dp) {
    COMPACT(12.dp, 4.dp, 8.dp),
    STANDARD(16.dp, 8.dp, 12.dp),
    ROOMY(20.dp, 12.dp, 16.dp),
}

data class Appearance(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val accent: Accent = Accent.SYSTEM,
    val font: AppFont = AppFont.MANROPE,
    val size: TextSize = TextSize.DEFAULT,
    val spacing: LayoutSpacing = LayoutSpacing.STANDARD,
) {
    /** True when any choice differs from [saved]; drives the Apply button. */
    fun differsFrom(saved: Appearance): Boolean = this != saved

    /** True when every choice is the app default; drives the Reset button. */
    val isDefault: Boolean get() = this == Appearance()

    fun write(prefs: MutablePreferences) {
        prefs[themeKey] = mode.name
        prefs[accentKey] = accent.name
        prefs[fontKey] = font.name
        prefs[sizeKey] = size.name
        prefs[spacingKey] = spacing.name
    }

    companion object {
        private val themeKey = stringPreferencesKey("theme")
        private val accentKey = stringPreferencesKey("appearance_accent")
        private val fontKey = stringPreferencesKey("appearance_font")
        private val sizeKey = stringPreferencesKey("appearance_size")
        private val spacingKey = stringPreferencesKey("appearance_spacing")

        fun read(prefs: Preferences): Appearance {
            val defaults = Appearance()
            return Appearance(
                mode = ThemeMode.entries.find { it.name == prefs[themeKey] } ?: defaults.mode,
                accent = Accent.entries.find { it.name == prefs[accentKey] } ?: defaults.accent,
                font = AppFont.entries.find { it.name == prefs[fontKey] } ?: defaults.font,
                size = TextSize.entries.find { it.name == prefs[sizeKey] } ?: defaults.size,
                spacing = LayoutSpacing.entries.find { it.name == prefs[spacingKey] } ?: defaults.spacing,
            )
        }
    }
}

internal val LocalAppearance = staticCompositionLocalOf { Appearance() }
