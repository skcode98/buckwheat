package com.danilkinkin.buckwheat.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackPreferencesTest {

    @Test
    fun defaultsPreserveExistingBehaviour() {
        val defaults = FeedbackPreferences()

        // Haptics were always requested, no sound was ever played, and the keypad
        // always opened in number mode.
        assertTrue(defaults.hapticsEnabled)
        assertFalse(defaults.soundsEnabled)
        assertTrue(defaults.keyboardHapticsEnabled)
        assertTrue(defaults.keyboardSoundEnabled)
        assertEquals(KeyboardStartMode.NUMBER, defaults.keyboardStartMode)

        assertTrue(defaults.isKeyboardHapticsActive)
        assertFalse(defaults.isKeyboardSoundActive)
    }

    @Test
    fun startModeParsesEveryStoredValue() {
        KeyboardStartMode.entries.forEach { mode ->
            assertEquals(mode, KeyboardStartMode.parse(mode.name))
        }
    }

    @Test
    fun startModeToleratesMissingBlankUnknownAndCase() {
        assertEquals(KeyboardStartMode.NUMBER, KeyboardStartMode.parse(null))
        assertEquals(KeyboardStartMode.NUMBER, KeyboardStartMode.parse(""))
        assertEquals(KeyboardStartMode.NUMBER, KeyboardStartMode.parse("   "))
        assertEquals(KeyboardStartMode.NUMBER, KeyboardStartMode.parse("MOON"))
        assertEquals(KeyboardStartMode.NUMBER, KeyboardStartMode.parse("123"))
        assertEquals(KeyboardStartMode.CALCULATOR, KeyboardStartMode.parse(" calculator "))
        assertEquals(KeyboardStartMode.CALCULATOR, KeyboardStartMode.parse("Calculator"))
        assertEquals(KeyboardStartMode.NUMBER, KeyboardStartMode.parse("\tnumber\n"))
    }

    @Test
    fun startModeDefaultIsNumberMode() {
        assertEquals(KeyboardStartMode.NUMBER, KeyboardStartMode.DEFAULT)
        assertEquals(KeyboardStartMode.NUMBER, FeedbackPreferences().keyboardStartMode)
    }

    @Test
    fun globalOffDisablesKeyboardEvenWhenKeyboardSwitchIsOn() {
        val preferences = FeedbackPreferences(
            hapticsEnabled = false,
            keyboardHapticsEnabled = true,
            soundsEnabled = false,
            keyboardSoundEnabled = true,
        )

        assertFalse(preferences.isKeyboardHapticsActive)
        assertFalse(preferences.isKeyboardSoundActive)
    }

    @Test
    fun keyboardSwitchCanOnlyNarrowTheGlobalSwitch() {
        // Global on + keyboard off = off.
        assertFalse(
            FeedbackPreferences(
                hapticsEnabled = true,
                keyboardHapticsEnabled = false,
            ).isKeyboardHapticsActive,
        )
        assertFalse(
            FeedbackPreferences(
                soundsEnabled = true,
                keyboardSoundEnabled = false,
            ).isKeyboardSoundActive,
        )

        // Global on + keyboard on = on.
        assertTrue(
            FeedbackPreferences(
                hapticsEnabled = true,
                keyboardHapticsEnabled = true,
            ).isKeyboardHapticsActive,
        )
        assertTrue(
            FeedbackPreferences(
                soundsEnabled = true,
                keyboardSoundEnabled = true,
            ).isKeyboardSoundActive,
        )
    }

    @Test
    fun fromRawFallsBackToDefaultsForMissingValues() {
        val preferences = FeedbackPreferences.fromRaw(
            hapticsEnabled = null,
            soundsEnabled = null,
            keyboardHapticsEnabled = null,
            keyboardSoundEnabled = null,
            keyboardStartMode = null,
        )

        assertEquals(FeedbackPreferences.DEFAULT, preferences)
    }

    @Test
    fun fromRawKeepsStoredValuesAndTolerantStartMode() {
        val preferences = FeedbackPreferences.fromRaw(
            hapticsEnabled = false,
            soundsEnabled = true,
            keyboardHapticsEnabled = false,
            keyboardSoundEnabled = false,
            keyboardStartMode = "calculator",
        )

        assertFalse(preferences.hapticsEnabled)
        assertTrue(preferences.soundsEnabled)
        assertFalse(preferences.keyboardHapticsEnabled)
        assertFalse(preferences.keyboardSoundEnabled)
        assertEquals(KeyboardStartMode.CALCULATOR, preferences.keyboardStartMode)
        assertFalse(preferences.isKeyboardHapticsActive)
        // Global sounds is on, but the keyboard switch narrows it off.
        assertFalse(preferences.isKeyboardSoundActive)
    }

    @Test
    fun fromRawToleratesUnknownStartMode() {
        assertEquals(
            KeyboardStartMode.NUMBER,
            FeedbackPreferences.fromRaw(
                hapticsEnabled = null,
                soundsEnabled = null,
                keyboardHapticsEnabled = null,
                keyboardSoundEnabled = null,
                keyboardStartMode = "legacy-mode",
            ).keyboardStartMode,
        )
    }
}
