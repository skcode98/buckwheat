package com.danilkinkin.buckwheat.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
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

// How strongly Material shapes (cards, sheets, buttons, fields) are rounded.
enum class CornerStyle { SHARP, DEFAULT, ROUNDED }

/**
 * Vertical rhythm for shared list rows and section paddings. Deliberately separate from
 * [LayoutSpacing]: spacing owns horizontal gutters and gaps, density owns how tall rows are.
 * [DEFAULT] reproduces the pre-density metrics.
 */
enum class UiDensity(val rowMinHeight: Dp, val rowPadding: Dp, val sectionPadding: Dp) {
    COMPACT(48.dp, 0.dp, 4.dp),
    DEFAULT(56.dp, 0.dp, 8.dp),
    COMFORTABLE(64.dp, 4.dp, 12.dp),
}

data class Appearance(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val accent: Accent = Accent.SYSTEM,
    val font: AppFont = AppFont.MANROPE,
    val size: TextSize = TextSize.DEFAULT,
    val spacing: LayoutSpacing = LayoutSpacing.STANDARD,
    val roundness: CornerStyle = CornerStyle.DEFAULT,
    val density: UiDensity = UiDensity.DEFAULT,
    val amoled: Boolean = false,
    val highContrast: Boolean = false,
    val reduceMotion: Boolean = false,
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
        prefs[roundnessKey] = roundness.name
        prefs[densityKey] = density.name
        prefs[amoledKey] = amoled
        prefs[highContrastKey] = highContrast
        prefs[reduceMotionKey] = reduceMotion
    }

    companion object {
        private val themeKey = stringPreferencesKey("theme")
        private val accentKey = stringPreferencesKey("appearance_accent")
        private val fontKey = stringPreferencesKey("appearance_font")
        private val sizeKey = stringPreferencesKey("appearance_size")
        private val spacingKey = stringPreferencesKey("appearance_spacing")
        private val roundnessKey = stringPreferencesKey("appearance_roundness")
        private val densityKey = stringPreferencesKey("appearance_density")
        private val amoledKey = booleanPreferencesKey("appearance_amoled")
        private val highContrastKey = booleanPreferencesKey("appearance_high_contrast")
        private val reduceMotionKey = booleanPreferencesKey("appearance_reduce_motion")

        fun read(prefs: Preferences): Appearance {
            val defaults = Appearance()
            return Appearance(
                mode = ThemeMode.entries.find { it.name == prefs[themeKey] } ?: defaults.mode,
                accent = Accent.entries.find { it.name == prefs[accentKey] } ?: defaults.accent,
                font = AppFont.entries.find { it.name == prefs[fontKey] } ?: defaults.font,
                size = TextSize.entries.find { it.name == prefs[sizeKey] } ?: defaults.size,
                spacing = LayoutSpacing.entries.find { it.name == prefs[spacingKey] } ?: defaults.spacing,
                roundness = CornerStyle.entries.find { it.name == prefs[roundnessKey] } ?: defaults.roundness,
                density = UiDensity.entries.find { it.name == prefs[densityKey] } ?: defaults.density,
                amoled = prefs[amoledKey] ?: defaults.amoled,
                highContrast = prefs[highContrastKey] ?: defaults.highContrast,
                reduceMotion = prefs[reduceMotionKey] ?: defaults.reduceMotion,
            )
        }
    }
}

internal val LocalAppearance = staticCompositionLocalOf { Appearance() }

/** Shared motion switch: true means keep state changes, drop non-essential animation time. */
internal val LocalReduceMotion = staticCompositionLocalOf { false }

/** Shared vertical-rhythm switch for common rows and sections. */
internal val LocalUiDensity = staticCompositionLocalOf { UiDensity.DEFAULT }
