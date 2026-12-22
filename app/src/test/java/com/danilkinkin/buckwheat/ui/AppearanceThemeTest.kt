package com.danilkinkin.buckwheat.ui

import androidx.compose.material3.darkColorScheme as materialDarkColorScheme
import androidx.compose.material3.lightColorScheme as materialLightColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceThemeTest {
    @Test fun amoledTurnsSurfacesBlackButKeepsAccentAndText() {
        val base = materialLightColorScheme()
        val amoled = base.withAmoled()

        assertEquals(Color.Black, amoled.background)
        assertEquals(Color.Black, amoled.surface)
        assertEquals(Color.Black, amoled.surfaceContainerLowest)
        assertTrue(amoled.surfaceContainerHigh.relativeLuminance() < base.surfaceContainerHigh.relativeLuminance())
        assertTrue(amoled.surfaceContainer.relativeLuminance() < base.surfaceContainer.relativeLuminance())
        // Text and accent roles are deliberately untouched.
        assertEquals(base.onSurface, amoled.onSurface)
        assertEquals(base.primary, amoled.primary)
        assertEquals(base.error, amoled.error)
    }

    @Test fun highContrastStrengthensSecondaryTextAndOutline() {
        listOf(
            materialLightColorScheme() to false,
            materialDarkColorScheme() to true,
        ).forEach { (base, dark) ->
            val high = base.withHighContrast(dark)
            assertTrue(
                "onSurfaceVariant contrast must grow (dark=$dark)",
                contrast(high.onSurfaceVariant, high.surface) > contrast(base.onSurfaceVariant, base.surface),
            )
            assertTrue(
                "outline contrast must grow (dark=$dark)",
                contrast(high.outline, high.surface) > contrast(base.outline, base.surface),
            )
            assertEquals(base.primary, high.primary)
        }
    }

    private fun contrast(first: Color, second: Color): Double {
        val firstLuminance = first.relativeLuminance().toDouble()
        val secondLuminance = second.relativeLuminance().toDouble()
        return (max(firstLuminance, secondLuminance) + 0.05) /
            (min(firstLuminance, secondLuminance) + 0.05)
    }
}
