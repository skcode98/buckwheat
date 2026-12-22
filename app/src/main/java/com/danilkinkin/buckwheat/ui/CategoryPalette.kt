package com.danilkinkin.buckwheat.ui

import androidx.compose.ui.graphics.Color
import kotlin.math.pow

/**
 * Fixed categorical palette for charts, category chips and widgets.
 *
 * Every entry keeps its hue and its position in the order across renders and data sets; only
 * the tone differs between light and dark themes. The colors are validated as-is (WCAG
 * contrast, CIEDE2000 distance and protanopia/deuteranopia/tritanopia separation) by
 * `CategoryPaletteTest` - never harmonize or otherwise shift their hue at render time.
 */
object CategoryPalette {
    /** Categorical colors in fixed order, tuned for light surfaces. */
    val lightColors = listOf(
        Color(0xFF783221), // red
        Color(0xFF846425), // amber
        Color(0xFF6F8F0D), // olive
        Color(0xFF318153), // green
        Color(0xFF1D949F), // teal
        Color(0xFF0D3CCA), // blue
        Color(0xFF431584), // violet
        Color(0xFF9F377C), // magenta
    )

    /** The same hues and order as [lightColors], re-toned for dark surfaces. */
    val darkColors = listOf(
        Color(0xFFDA6143),
        Color(0xFFDCA73D),
        Color(0xFFCADB94),
        Color(0xFF9ED0B3),
        Color(0xFF70E0EB),
        Color(0xFF7B96E8),
        Color(0xFF8D53DF),
        Color(0xFFB8639C),
    )

    /** Catch-all for "everything else" slices and untagged data. */
    val neutralLight = Color(0xFF5D5F5E)
    val neutralDark = Color(0xFF9E9E9E)

    /**
     * The validated palette, optionally reordered by [alternateByLuminance] for high-contrast
     * mode. No color value changes, so the existing contrast/DeltaE/CVD guarantees still hold.
     */
    fun colors(darkTheme: Boolean, highContrast: Boolean = false): List<Color> {
        val colors = if (darkTheme) darkColors else lightColors
        return if (highContrast) alternateByLuminance(colors) else colors
    }

    fun neutral(darkTheme: Boolean): Color = if (darkTheme) neutralDark else neutralLight

    /** Color at [index], wrapping around the fixed (or high-contrast) order. */
    fun color(index: Int, darkTheme: Boolean, highContrast: Boolean = false): Color {
        val colors = colors(darkTheme, highContrast)
        return colors[index.mod(colors.size)]
    }
}

/**
 * WCAG relative luminance of an sRGB [Color]. Pure and allocation-free; shared by the
 * high-contrast ordering and its unit test.
 */
internal fun Color.relativeLuminance(): Float {
    fun linear(channel: Float): Float =
        if (channel <= 0.04045f) channel / 12.92f
        else ((channel + 0.055f) / 1.055f).pow(2.4f)
    return 0.2126f * linear(red) + 0.7152f * linear(green) + 0.0722f * linear(blue)
}

/**
 * Orders [colors] brightest-darkest-brightest... so neighbouring categories differ in
 * lightness, the channel that survives all three dichromacies. The set is unchanged and the
 * result is deterministic for a given input.
 */
internal fun alternateByLuminance(colors: List<Color>): List<Color> {
    val sorted = colors.sortedBy { it.relativeLuminance() }
    val result = ArrayList<Color>(sorted.size)
    var low = 0
    var high = sorted.lastIndex
    var takeHigh = true
    while (low <= high) {
        result += if (takeHigh) sorted[high--] else sorted[low++]
        takeHigh = !takeHigh
    }
    return result
}
