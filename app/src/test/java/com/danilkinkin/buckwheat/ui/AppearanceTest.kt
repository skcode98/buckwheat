package com.danilkinkin.buckwheat.ui

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {
    @Test fun existingNightPreferenceSurvivesUpgrade() {
        val prefs = mutablePreferencesOf(stringPreferencesKey("theme") to "NIGHT")
        assertEquals(Appearance(mode = ThemeMode.NIGHT), Appearance.read(prefs))
    }

    @Test fun invalidChoicesFallBackIndividually() {
        val prefs = mutablePreferencesOf(
            stringPreferencesKey("theme") to "unknown",
            stringPreferencesKey("appearance_font") to "missing",
            stringPreferencesKey("appearance_accent") to "OCEAN",
        )
        assertEquals(Appearance(accent = Accent.OCEAN), Appearance.read(prefs))
    }

    @Test fun allChoicesRoundTripAndResetKeepsOtherSettings() {
        val unrelated = stringPreferencesKey("unrelated")
        val prefs = mutablePreferencesOf(unrelated to "keep")
        val choices = Appearance(ThemeMode.LIGHT, Accent.FOREST, AppFont.SERIF, TextSize.LARGE, LayoutSpacing.ROOMY)
        choices.write(prefs)
        assertEquals(choices, Appearance.read(prefs))
        Appearance().write(prefs)
        assertEquals(Appearance(), Appearance.read(prefs))
        assertEquals("keep", prefs[unrelated])
    }

    @Test fun defaultKeepsExistingMetricsAndPresetsAreOrdered() {
        val defaults = Appearance()
        assertEquals(1f, defaults.size.scale)
        assertEquals(16f, defaults.spacing.gutter.value)
        assertTrue(LayoutSpacing.COMPACT.gutter < defaults.spacing.gutter)
        assertTrue(LayoutSpacing.ROOMY.gutter > defaults.spacing.gutter)
        assertTrue(TextSize.SMALL.scale < 1f && TextSize.LARGE.scale > 1f)
    }
}
