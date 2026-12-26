package com.danilkinkin.buckwheat.ui

import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {
    @Test fun independentControlStylesSurviveSaveAndReset() {
        val prefs = mutablePreferencesOf()
        val mixed = Appearance(iconStyle = ControlStyle.DARK, buttonStyle = ControlStyle.OUTLINE)
        mixed.write(prefs)
        assertEquals(mixed, Appearance.read(prefs))
        prefs[stringPreferencesKey("appearance_icons")] = "unknown"
        assertEquals(mixed.copy(iconStyle = ControlStyle.MATERIAL), Appearance.read(prefs))
        Appearance().write(prefs)
        assertTrue(Appearance.read(prefs).isDefault)
    }

    @Test fun existingNightPreferenceSurvivesUpgrade() {
        val prefs = mutablePreferencesOf(stringPreferencesKey("theme") to "NIGHT")
        assertEquals(Appearance(mode = ThemeMode.NIGHT), Appearance.read(prefs))
    }

    @Test fun invalidChoicesFallBackIndividually() {
        val prefs = mutablePreferencesOf(
            stringPreferencesKey("theme") to "unknown",
            stringPreferencesKey("appearance_font") to "missing",
            stringPreferencesKey("appearance_accent") to "OCEAN",
            stringPreferencesKey("appearance_roundness") to "pill",
            stringPreferencesKey("appearance_density") to "huge",
            stringPreferencesKey("appearance_key_shape") to "hexagon",
            stringPreferencesKey("appearance_key_height") to "giant",
        )
        assertEquals(
            Appearance(
                accent = Accent.OCEAN,
                roundness = CornerStyle.DEFAULT,
                density = UiDensity.DEFAULT,
                keyShape = KeyboardKeyShape.ROUNDED,
                keyHeight = KeyboardKeyHeight.DEFAULT,
            ),
            Appearance.read(prefs),
        )
    }

    @Test fun legacyPreferencesKeepNewDefaults() {
        val prefs = mutablePreferencesOf(
            stringPreferencesKey("theme") to "NIGHT",
            stringPreferencesKey("appearance_accent") to "PLUM",
            stringPreferencesKey("appearance_font") to "SERIF",
            stringPreferencesKey("appearance_size") to "LARGE",
            stringPreferencesKey("appearance_spacing") to "ROOMY",
        )
        val read = Appearance.read(prefs)
        assertEquals(ThemeMode.NIGHT, read.mode)
        assertEquals(Accent.PLUM, read.accent)
        assertEquals(AppFont.SERIF, read.font)
        assertEquals(TextSize.LARGE, read.size)
        assertEquals(LayoutSpacing.ROOMY, read.spacing)
        assertEquals(CornerStyle.DEFAULT, read.roundness)
        assertEquals(UiDensity.DEFAULT, read.density)
        assertEquals(KeyboardKeyShape.ROUNDED, read.keyShape)
        assertEquals(KeyboardKeyHeight.DEFAULT, read.keyHeight)
        assertFalse(read.amoled)
        assertFalse(read.highContrast)
        assertFalse(read.reduceMotion)
    }

    @Test fun allChoicesRoundTripAndResetKeepsOtherSettings() {
        val unrelated = stringPreferencesKey("unrelated")
        val prefs = mutablePreferencesOf(unrelated to "keep")
        val choices = Appearance(
            mode = ThemeMode.LIGHT,
            accent = Accent.FOREST,
            font = AppFont.SERIF,
            size = TextSize.LARGE,
            spacing = LayoutSpacing.ROOMY,
            roundness = CornerStyle.ROUNDED,
            density = UiDensity.COMFORTABLE,
            amoled = true,
            highContrast = true,
            reduceMotion = true,
            keyShape = KeyboardKeyShape.PILL,
            keyHeight = KeyboardKeyHeight.TALL,
        )
        choices.write(prefs)
        assertEquals(choices, Appearance.read(prefs))
        Appearance().write(prefs)
        assertEquals(Appearance(), Appearance.read(prefs))
        assertEquals("keep", prefs[unrelated])
    }

    @Test fun booleansDefaultToOffAndSurviveIndividually() {
        val defaults = Appearance()
        assertFalse(defaults.amoled)
        assertFalse(defaults.highContrast)
        assertFalse(defaults.reduceMotion)

        listOf(
            "appearance_amoled" to { a: Appearance -> a.copy(amoled = true) },
            "appearance_high_contrast" to { a: Appearance -> a.copy(highContrast = true) },
            "appearance_reduce_motion" to { a: Appearance -> a.copy(reduceMotion = true) },
        ).forEach { (key, change) ->
            val prefs = mutablePreferencesOf(booleanPreferencesKey(key) to true)
            assertEquals(change(Appearance()), Appearance.read(prefs))
        }
    }

    @Test fun defaultKeepsExistingMetricsAndPresetsAreOrdered() {
        val defaults = Appearance()
        assertEquals(1f, defaults.size.scale)
        assertEquals(16f, defaults.spacing.gutter.value)
        assertEquals(CornerStyle.DEFAULT, defaults.roundness)
        assertEquals(UiDensity.DEFAULT, defaults.density)
        assertTrue(LayoutSpacing.COMPACT.gutter < defaults.spacing.gutter)
        assertTrue(LayoutSpacing.ROOMY.gutter > defaults.spacing.gutter)
        assertTrue(TextSize.SMALL.scale < 1f && TextSize.LARGE.scale > 1f)
    }

    @Test fun densityIsOrderedAndIndependentFromLayoutSpacing() {
        assertTrue(UiDensity.COMPACT.rowMinHeight < UiDensity.DEFAULT.rowMinHeight)
        assertTrue(UiDensity.COMFORTABLE.rowMinHeight > UiDensity.DEFAULT.rowMinHeight)
        assertTrue(UiDensity.COMPACT.sectionPadding < UiDensity.DEFAULT.sectionPadding)
        assertTrue(UiDensity.COMFORTABLE.sectionPadding > UiDensity.DEFAULT.sectionPadding)
        // Density never changes the horizontal gutter owned by LayoutSpacing.
        assertEquals(16f, LayoutSpacing.STANDARD.gutter.value)
        assertEquals(16f, Appearance().spacing.gutter.value)
    }

    @Test fun applyAndResetEnablementFollowTheDraft() {
        val saved = Appearance()
        assertFalse(saved.differsFrom(saved))
        assertTrue(saved.isDefault)
        listOf(
            saved.copy(mode = ThemeMode.NIGHT),
            saved.copy(accent = Accent.PLUM),
            saved.copy(font = AppFont.SERIF),
            saved.copy(size = TextSize.LARGE),
            saved.copy(spacing = LayoutSpacing.ROOMY),
            saved.copy(roundness = CornerStyle.ROUNDED),
            saved.copy(density = UiDensity.COMFORTABLE),
            saved.copy(amoled = true),
            saved.copy(highContrast = true),
            saved.copy(reduceMotion = true),
            saved.copy(keyShape = KeyboardKeyShape.SQUARE),
            saved.copy(keyHeight = KeyboardKeyHeight.COMPACT),
        ).forEach { changed ->
            assertTrue(changed.differsFrom(saved))
            assertFalse(changed.isDefault)
        }
        // Reset is meaningful even when nothing is dirty, as long as the saved look is not the default.
        val custom = Appearance(accent = Accent.OCEAN)
        assertFalse(custom.differsFrom(custom))
        assertFalse(custom.isDefault)
    }

    @Test fun keyboardKeyPreferencesSurviveIndividually() {
        assertEquals(
            Appearance(keyShape = KeyboardKeyShape.PILL),
            Appearance.read(
                mutablePreferencesOf(stringPreferencesKey("appearance_key_shape") to "PILL")
            ),
        )
        assertEquals(
            Appearance(keyHeight = KeyboardKeyHeight.TALL),
            Appearance.read(
                mutablePreferencesOf(stringPreferencesKey("appearance_key_height") to "TALL")
            ),
        )
    }

    @Test fun keyboardKeyDefaultsMatchTodayAndHeightOnlyChangesTheVerticalInset() {
        val defaults = Appearance()
        assertEquals(KeyboardKeyShape.ROUNDED, defaults.keyShape)
        assertEquals(KeyboardKeyHeight.DEFAULT, defaults.keyHeight)

        val base = 6.dp
        // Default is the historical gap exactly: the keyboard looks untouched.
        assertEquals(base.value, KeyboardKeyHeight.DEFAULT.verticalGap(base).value)
        // Compact leaves more air (shorter keys), tall fills more of the cell.
        assertTrue(KeyboardKeyHeight.COMPACT.verticalGap(base) > base)
        assertTrue(KeyboardKeyHeight.TALL.verticalGap(base) < base)
        assertTrue(KeyboardKeyHeight.TALL.verticalGap(base) >= 0.dp)
        // Height never feeds horizontal geometry, so columns and 320dp stay intact.
        assertEquals(16f, defaults.spacing.gutter.value)
    }
}
