package com.danilkinkin.buckwheat.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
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

/** Silhouette of the custom keyboard keys. [ROUNDED] keeps the legacy per-key radii. */
enum class KeyboardKeyShape { ROUNDED, SQUARE, PILL }

/**
 * How much vertical room a key leaves inside its grid cell. The keyboard keeps its
 * row weights, so a key only grows or shrinks inside the same cell: [COMPACT] adds
 * air, [TALL] removes it, and [DEFAULT] reproduces the historical gap exactly.
 */
enum class KeyboardKeyHeight(val verticalGapScale: Float) {
    COMPACT(1.5f),
    DEFAULT(1f),
    TALL(0.25f);

    /** Vertical inset for the key cell; horizontal gaps never change. */
    fun verticalGap(base: Dp): Dp = base * verticalGapScale
}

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

enum class ControlStyle { MATERIAL, DARK, TONAL, OUTLINE }

enum class DynamicIslandSize { SMALL, DEFAULT, LARGE }
enum class DynamicIslandShape { PILL, ROUNDED, SQUARE }
enum class DynamicIslandLocation { TOP_START, TOP_CENTER, TOP_END }

data class Appearance(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    // Default follows phone Material You (dynamic) when available; user choice always wins.
    val accent: Accent = Accent.SYSTEM,
    val font: AppFont = AppFont.MANROPE,
    val size: TextSize = TextSize.DEFAULT,
    val spacing: LayoutSpacing = LayoutSpacing.STANDARD,
    val roundness: CornerStyle = CornerStyle.DEFAULT,
    val density: UiDensity = UiDensity.DEFAULT,
    val amoled: Boolean = false,
    val highContrast: Boolean = false,
    val reduceMotion: Boolean = false,
    val keyShape: KeyboardKeyShape = KeyboardKeyShape.ROUNDED,
    val keyHeight: KeyboardKeyHeight = KeyboardKeyHeight.DEFAULT,
    val iconStyle: ControlStyle = ControlStyle.MATERIAL,
    val buttonStyle: ControlStyle = ControlStyle.MATERIAL,
    val buttonCorners: CornerStyle = CornerStyle.DEFAULT,
    // Lock stops accidental drags from resizing the keyboard.
    val keyboardHeightLocked: Boolean = false,
    // Saved keyboard height as a fraction of screen height; -1f = system default.
    val keyboardHeightFraction: Float = -1f,
    // Home greeting can be hidden from Appearance settings.
    val showHomeGreeting: Boolean = true,
    // Top Dynamic Island alert pill can be hidden and shaped from Appearance settings.
    val showDynamicIsland: Boolean = true,
    val dynamicIslandSize: DynamicIslandSize = DynamicIslandSize.DEFAULT,
    val dynamicIslandShape: DynamicIslandShape = DynamicIslandShape.PILL,
    val dynamicIslandLocation: DynamicIslandLocation = DynamicIslandLocation.TOP_CENTER,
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
        prefs[keyShapeKey] = keyShape.name
        prefs[keyHeightKey] = keyHeight.name
        prefs[iconsKey] = iconStyle.name
        prefs[buttonCornersKey] = buttonCorners.name
        prefs[buttonsKey] = buttonStyle.name
        prefs[keyboardHeightLockedKey] = keyboardHeightLocked
        prefs[keyboardHeightFractionKey] = keyboardHeightFraction
        prefs[showHomeGreetingKey] = showHomeGreeting
        prefs[showDynamicIslandKey] = showDynamicIsland
        prefs[dynamicIslandSizeKey] = dynamicIslandSize.name
        prefs[dynamicIslandShapeKey] = dynamicIslandShape.name
        prefs[dynamicIslandLocationKey] = dynamicIslandLocation.name
    }

    companion object {
        private val themeKey = stringPreferencesKey("theme")
        private val iconsKey = stringPreferencesKey("appearance_icons")
        private val buttonCornersKey = stringPreferencesKey("button_corners")
        private val buttonsKey = stringPreferencesKey("appearance_buttons")
        private val accentKey = stringPreferencesKey("appearance_accent")
        private val fontKey = stringPreferencesKey("appearance_font")
        private val sizeKey = stringPreferencesKey("appearance_size")
        private val spacingKey = stringPreferencesKey("appearance_spacing")
        private val roundnessKey = stringPreferencesKey("appearance_roundness")
        private val densityKey = stringPreferencesKey("appearance_density")
        private val amoledKey = booleanPreferencesKey("appearance_amoled")
        private val highContrastKey = booleanPreferencesKey("appearance_high_contrast")
        private val reduceMotionKey = booleanPreferencesKey("appearance_reduce_motion")
        private val keyShapeKey = stringPreferencesKey("appearance_key_shape")
        private val keyHeightKey = stringPreferencesKey("appearance_key_height")
        private val keyboardHeightLockedKey = booleanPreferencesKey("appearance_keyboard_height_locked")
        private val keyboardHeightFractionKey = floatPreferencesKey("appearance_keyboard_height_fraction")
        private val showHomeGreetingKey = booleanPreferencesKey("appearance_show_home_greeting")
        private val showDynamicIslandKey = booleanPreferencesKey("appearance_show_dynamic_island")
        private val dynamicIslandSizeKey = stringPreferencesKey("appearance_island_size")
        private val dynamicIslandShapeKey = stringPreferencesKey("appearance_island_shape")
        private val dynamicIslandLocationKey = stringPreferencesKey("appearance_island_location")

        fun read(prefs: Preferences): Appearance {
            val defaults = Appearance()
            return Appearance(
                mode = ThemeMode.entries.find { it.name == prefs[themeKey] } ?: defaults.mode,
                iconStyle = ControlStyle.entries.find { it.name == prefs[iconsKey] } ?: defaults.iconStyle,
                buttonCorners = CornerStyle.entries.find { it.name == prefs[buttonCornersKey] } ?: defaults.buttonCorners,
                buttonStyle = ControlStyle.entries.find { it.name == prefs[buttonsKey] } ?: defaults.buttonStyle,
                accent = Accent.entries.find { it.name == prefs[accentKey] } ?: defaults.accent,
                font = AppFont.entries.find { it.name == prefs[fontKey] } ?: defaults.font,
                size = TextSize.entries.find { it.name == prefs[sizeKey] } ?: defaults.size,
                spacing = LayoutSpacing.entries.find { it.name == prefs[spacingKey] } ?: defaults.spacing,
                roundness = CornerStyle.entries.find { it.name == prefs[roundnessKey] } ?: defaults.roundness,
                density = UiDensity.entries.find { it.name == prefs[densityKey] } ?: defaults.density,
                amoled = prefs[amoledKey] ?: defaults.amoled,
                highContrast = prefs[highContrastKey] ?: defaults.highContrast,
                reduceMotion = prefs[reduceMotionKey] ?: defaults.reduceMotion,
                keyShape = KeyboardKeyShape.entries.find { it.name == prefs[keyShapeKey] }
                    ?: defaults.keyShape,
                keyHeight = KeyboardKeyHeight.entries.find { it.name == prefs[keyHeightKey] }
                    ?: defaults.keyHeight,
                keyboardHeightLocked = prefs[keyboardHeightLockedKey] ?: defaults.keyboardHeightLocked,
                keyboardHeightFraction = prefs[keyboardHeightFractionKey]
                    ?: defaults.keyboardHeightFraction,
                showHomeGreeting = prefs[showHomeGreetingKey] ?: defaults.showHomeGreeting,
                showDynamicIsland = prefs[showDynamicIslandKey] ?: defaults.showDynamicIsland,
                dynamicIslandSize = DynamicIslandSize.entries.find { it.name == prefs[dynamicIslandSizeKey] }
                    ?: defaults.dynamicIslandSize,
                dynamicIslandShape = DynamicIslandShape.entries.find { it.name == prefs[dynamicIslandShapeKey] }
                    ?: defaults.dynamicIslandShape,
                dynamicIslandLocation = DynamicIslandLocation.entries.find { it.name == prefs[dynamicIslandLocationKey] }
                    ?: defaults.dynamicIslandLocation,
            )
        }
    }
}

internal val LocalAppearance = staticCompositionLocalOf { Appearance() }

/** Per-category color/icon overrides; empty means every category keeps its automatic look. */
internal val LocalCategoryOverrides = staticCompositionLocalOf { CategoryOverrides.EMPTY }

/** Shared motion switch: true means keep state changes, drop non-essential animation time. */
internal val LocalReduceMotion = staticCompositionLocalOf { false }

/** Shared vertical-rhythm switch for common rows and sections. */
internal val LocalUiDensity = staticCompositionLocalOf { UiDensity.DEFAULT }
