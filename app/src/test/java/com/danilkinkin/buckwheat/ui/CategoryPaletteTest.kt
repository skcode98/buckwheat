package com.danilkinkin.buckwheat.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.cbrt
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Accessibility guard rails for [CategoryPalette].
 *
 * The palette must stay readable on the app surface (WCAG 3:1 for non-text graphics) and every
 * color must stay tellable apart from its neighbors - also for the three dichromacy types. Color
 * math is implemented here on purpose: no extra test dependency and the thresholds are explicit.
 */
class CategoryPaletteTest {
    @Test
    fun lightPaletteMeetsContrastAndDistance() {
        val colors = CategoryPalette.lightColors + CategoryPalette.neutralLight
        assertContrast(colors, SURFACE_LIGHT, "light")
        assertDistances(colors, MIN_ADJACENT_DELTA_E, MIN_PAIR_DELTA_E, "light")
    }

    @Test
    fun darkPaletteMeetsContrastAndDistance() {
        val colors = CategoryPalette.darkColors + CategoryPalette.neutralDark
        assertContrast(colors, SURFACE_DARK, "dark")
        assertDistances(colors, MIN_ADJACENT_DELTA_E, MIN_PAIR_DELTA_E, "dark")
    }

    @Test
    fun lightPaletteStaysSeparatedUnderColorVisionDeficiency() {
        val colors = CategoryPalette.lightColors + CategoryPalette.neutralLight
        ColorVisionDeficiency.entries.forEach { deficiency ->
            assertSimulated(colors, SURFACE_LIGHT, deficiency, "light")
        }
    }

    @Test
    fun darkPaletteStaysSeparatedUnderColorVisionDeficiency() {
        val colors = CategoryPalette.darkColors + CategoryPalette.neutralDark
        ColorVisionDeficiency.entries.forEach { deficiency ->
            assertSimulated(colors, SURFACE_DARK, deficiency, "dark")
        }
    }

    @Test
    fun orderIsFixedAndWrapsAround() {
        assertEquals(CategoryPalette.lightColors.size, CategoryPalette.darkColors.size)
        assertEquals(8, CategoryPalette.lightColors.size)
        assertEquals(CategoryPalette.lightColors, CategoryPalette.colors(darkTheme = false))
        assertEquals(CategoryPalette.darkColors, CategoryPalette.colors(darkTheme = true))
        assertEquals(CategoryPalette.lightColors[0], CategoryPalette.color(CategoryPalette.lightColors.size, false))
        assertEquals(CategoryPalette.darkColors[0], CategoryPalette.color(CategoryPalette.darkColors.size, true))
        assertEquals(CategoryPalette.neutralLight, CategoryPalette.neutral(darkTheme = false))
        assertEquals(CategoryPalette.neutralDark, CategoryPalette.neutral(darkTheme = true))
    }

    @Test
    fun darkThemeOnlyRetonesThePalette() {
        CategoryPalette.lightColors.zip(CategoryPalette.darkColors).forEach { (light, dark) ->
            assertTrue(
                "dark tone must be lighter than light tone",
                relativeLuminance(dark) > relativeLuminance(light),
            )
        }
        assertTrue(
            "dark neutral must be lighter than light neutral",
            relativeLuminance(CategoryPalette.neutralDark) > relativeLuminance(CategoryPalette.neutralLight),
        )
    }

    /**
     * High-contrast mode reuses the exact colors validated above and only reorders them by
     * luminance, the channel that survives dichromacy. No new color is introduced.
     */
    @Test
    fun highContrastReusesValidatedColorsAndAlternatesLuminance() {
        listOf(false, true).forEach { dark ->
            val base = CategoryPalette.colors(dark)
            val ordered = CategoryPalette.colors(dark, highContrast = true)
            assertEquals(base.size, ordered.size)
            assertEquals(base.map { it.value }.toSet(), ordered.map { it.value }.toSet())

            val luminance = ordered.map { relativeLuminance(it) }
            assertEquals(luminance.maxOrNull()!!, luminance.first(), 1e-9)
            val deltas = luminance.zipWithNext { first, second -> second - first }
            deltas.zipWithNext().forEachIndexed { index, (first, second) ->
                assertTrue(
                    "high-contrast order[$index] must alternate light/dark (dark=$dark)",
                    first * second < 0,
                )
            }
        }
    }

    @Test
    fun highContrastLookupWrapsTheReorderedPalette() {
        val ordered = CategoryPalette.colors(darkTheme = false, highContrast = true)
        assertEquals(ordered[0], CategoryPalette.color(ordered.size, darkTheme = false, highContrast = true))
        assertEquals(ordered[1], CategoryPalette.color(ordered.size + 1, darkTheme = false, highContrast = true))
        // Default look keeps the original fixed order.
        assertEquals(CategoryPalette.lightColors[0], CategoryPalette.color(0, darkTheme = false))
    }

    private fun assertContrast(colors: List<Color>, surface: Color, label: String) {
        colors.forEachIndexed { index, color ->
            val ratio = contrastRatio(color, surface)
            assertTrue(
                "$label[$index] contrast ${round(ratio)} < $MIN_CONTRAST",
                ratio >= MIN_CONTRAST,
            )
        }
    }

    private fun assertDistances(
        colors: List<Color>,
        minAdjacent: Double,
        minPair: Double,
        label: String,
    ) {
        val labs = colors.map(::toLab)
        labs.zipWithNext().forEachIndexed { index, (first, second) ->
            val deltaE = deltaE2000(first, second)
            assertTrue(
                "$label adjacent[$index,$index+1] deltaE ${round(deltaE)} < $minAdjacent",
                deltaE >= minAdjacent,
            )
        }
        for (first in labs.indices) {
            for (second in first + 1 until labs.size) {
                val deltaE = deltaE2000(labs[first], labs[second])
                assertTrue(
                    "$label pair[$first,$second] deltaE ${round(deltaE)} < $minPair",
                    deltaE >= minPair,
                )
            }
        }
    }

    private fun assertSimulated(
        colors: List<Color>,
        surface: Color,
        deficiency: ColorVisionDeficiency,
        label: String,
    ) {
        val simulated = colors.map { simulateColorVisionDeficiency(it, deficiency) }
        val context = "$label ${deficiency.name.lowercase()}"
        assertContrast(simulated, surface, context)
        assertDistances(simulated, MIN_SIMULATED_ADJACENT_DELTA_E, MIN_SIMULATED_PAIR_DELTA_E, context)
    }

    private fun round(value: Double): String = "%.2f".format(value)

    private fun contrastRatio(first: Color, second: Color): Double {
        val firstLuminance = relativeLuminance(first)
        val secondLuminance = relativeLuminance(second)
        return (max(firstLuminance, secondLuminance) + 0.05) / (min(firstLuminance, secondLuminance) + 0.05)
    }

    private fun relativeLuminance(color: Color): Double =
        0.2126 * linearize(color.red) + 0.7152 * linearize(color.green) + 0.0722 * linearize(color.blue)

    private fun linearize(channel: Float): Double {
        val value = channel.toDouble()
        return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }

    private fun delinearize(value: Double): Double =
        if (value <= 0.0031308) value * 12.92 else 1.055 * value.pow(1.0 / 2.4) - 0.055

    private fun toLab(color: Color): DoubleArray {
        val red = linearize(color.red)
        val green = linearize(color.green)
        val blue = linearize(color.blue)
        val x = 0.4124564 * red + 0.3575761 * green + 0.1804375 * blue
        val y = 0.2126729 * red + 0.7151522 * green + 0.0721750 * blue
        val z = 0.0193339 * red + 0.1191920 * green + 0.9503041 * blue

        fun pivot(value: Double): Double =
            if (value > 216.0 / 24389.0) cbrt(value) else (24389.0 / 27.0 * value + 16.0) / 116.0

        val fx = pivot(x / 0.95047)
        val fy = pivot(y)
        val fz = pivot(z / 1.08883)
        return doubleArrayOf(116.0 * fy - 16.0, 500.0 * (fx - fy), 200.0 * (fy - fz))
    }

    private fun deltaE2000(first: DoubleArray, second: DoubleArray): Double {
        val l1 = first[0]
        val a1 = first[1]
        val b1 = first[2]
        val l2 = second[0]
        val a2 = second[1]
        val b2 = second[2]

        val chroma1 = sqrt(a1 * a1 + b1 * b1)
        val chroma2 = sqrt(a2 * a2 + b2 * b2)
        val meanChroma = (chroma1 + chroma2) / 2
        val meanChroma7 = meanChroma.pow(7)
        val g = 0.5 * (1 - sqrt(meanChroma7 / (meanChroma7 + 25.0.pow(7))))

        val a1Prime = a1 * (1 + g)
        val a2Prime = a2 * (1 + g)
        val chroma1Prime = sqrt(a1Prime * a1Prime + b1 * b1)
        val chroma2Prime = sqrt(a2Prime * a2Prime + b2 * b2)
        val hue1Prime = (atan2(b1, a1Prime) * 180 / Math.PI + 360) % 360
        val hue2Prime = (atan2(b2, a2Prime) * 180 / Math.PI + 360) % 360

        val deltaL = l2 - l1
        val deltaC = chroma2Prime - chroma1Prime
        var deltaHue = 0.0
        if (chroma1Prime * chroma2Prime != 0.0) {
            deltaHue = hue2Prime - hue1Prime
            if (deltaHue > 180) deltaHue -= 360 else if (deltaHue < -180) deltaHue += 360
        }
        val deltaH = 2 * sqrt(chroma1Prime * chroma2Prime) * sin(deltaHue * Math.PI / 360)

        val meanL = (l1 + l2) / 2
        val meanChromaPrime = (chroma1Prime + chroma2Prime) / 2
        var meanHue = hue1Prime + hue2Prime
        if (chroma1Prime * chroma2Prime != 0.0) {
            meanHue = if (kotlin.math.abs(hue1Prime - hue2Prime) <= 180) {
                (hue1Prime + hue2Prime) / 2
            } else if (hue1Prime + hue2Prime < 360) {
                (hue1Prime + hue2Prime + 360) / 2
            } else {
                (hue1Prime + hue2Prime - 360) / 2
            }
        }

        val t = 1 - 0.17 * cos((meanHue - 30) * Math.PI / 180) +
            0.24 * cos(2 * meanHue * Math.PI / 180) +
            0.32 * cos((3 * meanHue + 6) * Math.PI / 180) -
            0.20 * cos((4 * meanHue - 63) * Math.PI / 180)
        val deltaTheta = 30 * exp(-((meanHue - 275) / 25).pow(2))
        val rc = 2 * sqrt(meanChromaPrime.pow(7) / (meanChromaPrime.pow(7) + 25.0.pow(7)))
        val sl = 1 + (0.015 * (meanL - 50).pow(2)) / sqrt(20 + (meanL - 50).pow(2))
        val sc = 1 + 0.045 * meanChromaPrime
        val sh = 1 + 0.015 * meanChromaPrime * t
        val rt = -sin(2 * deltaTheta * Math.PI / 180) * rc

        return sqrt(
            (deltaL / sl).pow(2) + (deltaC / sc).pow(2) + (deltaH / sh).pow(2) +
                rt * (deltaC / sc) * (deltaH / sh),
        )
    }

    /**
     * Dichromacy simulation (Machado et al. 2009, severity 1.0) applied in linear RGB.
     */
    private fun simulateColorVisionDeficiency(color: Color, deficiency: ColorVisionDeficiency): Color {
        val linear = doubleArrayOf(linearize(color.red), linearize(color.green), linearize(color.blue))
        val matrix = when (deficiency) {
            ColorVisionDeficiency.PROTANOPIA -> arrayOf(
                doubleArrayOf(0.152286, 1.052583, -0.204868),
                doubleArrayOf(0.114503, 0.786281, 0.099216),
                doubleArrayOf(-0.003882, -0.048116, 1.051998),
            )
            ColorVisionDeficiency.DEUTERANOPIA -> arrayOf(
                doubleArrayOf(0.367322, 0.860646, -0.227968),
                doubleArrayOf(0.280085, 0.672501, 0.047413),
                doubleArrayOf(-0.011820, 0.042940, 0.968881),
            )
            ColorVisionDeficiency.TRITANOPIA -> arrayOf(
                doubleArrayOf(1.255528, -0.076749, -0.178779),
                doubleArrayOf(-0.078411, 0.930809, 0.147602),
                doubleArrayOf(0.004733, 0.691367, 0.303900),
            )
        }
        val simulated = DoubleArray(3) { row ->
            (matrix[row][0] * linear[0] + matrix[row][1] * linear[1] + matrix[row][2] * linear[2])
                .coerceIn(0.0, 1.0)
        }
        return Color(
            red = delinearize(simulated[0]).toFloat(),
            green = delinearize(simulated[1]).toFloat(),
            blue = delinearize(simulated[2]).toFloat(),
        )
    }

    private enum class ColorVisionDeficiency { PROTANOPIA, DEUTERANOPIA, TRITANOPIA }

    private companion object {
        // White is the worst case for the light surface (theme neutral tone 99 is near white).
        val SURFACE_LIGHT = Color(0xFFFFFFFF)

        // Representative dark surface (Material dark neutral tone 10 family).
        val SURFACE_DARK = Color(0xFF1C1B1F)

        // WCAG 2.x non-text minimum.
        const val MIN_CONTRAST = 3.0

        // Normal vision: easily distinguishable neighbors, never confusable overall.
        const val MIN_ADJACENT_DELTA_E = 10.0
        const val MIN_PAIR_DELTA_E = 6.0

        // After dichromacy simulation the same separation must hold with a small margin.
        const val MIN_SIMULATED_ADJACENT_DELTA_E = 8.0
        const val MIN_SIMULATED_PAIR_DELTA_E = 6.0
    }
}
