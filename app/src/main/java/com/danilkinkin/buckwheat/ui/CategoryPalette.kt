package com.danilkinkin.buckwheat.ui

import androidx.compose.ui.graphics.Color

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

    fun colors(darkTheme: Boolean): List<Color> = if (darkTheme) darkColors else lightColors

    fun neutral(darkTheme: Boolean): Color = if (darkTheme) neutralDark else neutralLight

    /** Color at [index], wrapping around the fixed order. */
    fun color(index: Int, darkTheme: Boolean): Color {
        val colors = colors(darkTheme)
        return colors[index.mod(colors.size)]
    }
}
