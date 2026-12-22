package com.danilkinkin.buckwheat.settings

/**
 * Which keypad the custom keyboard shows when it is first composed.
 *
 * [NUMBER] is the historical behaviour (calculator mode was always opt-in per session),
 * so it stays the default. Stored as a plain enum name and parsed tolerantly: a missing,
 * blank, unknown or legacy value reads as [DEFAULT] instead of failing.
 */
enum class KeyboardStartMode {
    NUMBER,
    CALCULATOR,
    ;

    companion object {
        val DEFAULT = NUMBER

        fun parse(raw: String?): KeyboardStartMode =
            entries.firstOrNull {
                it.name.equals(raw?.trim(), ignoreCase = true)
            } ?: DEFAULT
    }
}

/**
 * Haptic and sound feedback preferences.
 *
 * Defaults preserve the behaviour before the settings existed: haptics were always
 * requested (subject to the Android system setting), no sound was ever played, and the
 * keyboard always started in number mode.
 *
 * Precedence is a master gate, never an override: a global switch off disables the
 * feature everywhere, and the matching keyboard switch can only narrow it further. A
 * keyboard switch on can never re-enable feedback while the global switch is off.
 */
data class FeedbackPreferences(
    val hapticsEnabled: Boolean = true,
    val soundsEnabled: Boolean = false,
    val keyboardHapticsEnabled: Boolean = true,
    val keyboardSoundEnabled: Boolean = true,
    val keyboardStartMode: KeyboardStartMode = KeyboardStartMode.DEFAULT,
) {
    /** Effective keyboard haptics: global AND keyboard-specific. */
    val isKeyboardHapticsActive: Boolean
        get() = hapticsEnabled && keyboardHapticsEnabled

    /** Effective keyboard sound: global AND keyboard-specific. */
    val isKeyboardSoundActive: Boolean
        get() = soundsEnabled && keyboardSoundEnabled

    companion object {
        val DEFAULT = FeedbackPreferences()

        /**
         * Tolerant read of raw DataStore values. Missing booleans fall back to the
         * defaults and the start mode goes through [KeyboardStartMode.parse], so an
         * unknown stored value never breaks the keyboard.
         */
        fun fromRaw(
            hapticsEnabled: Boolean?,
            soundsEnabled: Boolean?,
            keyboardHapticsEnabled: Boolean?,
            keyboardSoundEnabled: Boolean?,
            keyboardStartMode: String?,
        ): FeedbackPreferences = FeedbackPreferences(
            hapticsEnabled = hapticsEnabled ?: DEFAULT.hapticsEnabled,
            soundsEnabled = soundsEnabled ?: DEFAULT.soundsEnabled,
            keyboardHapticsEnabled = keyboardHapticsEnabled ?: DEFAULT.keyboardHapticsEnabled,
            keyboardSoundEnabled = keyboardSoundEnabled ?: DEFAULT.keyboardSoundEnabled,
            keyboardStartMode = KeyboardStartMode.parse(keyboardStartMode),
        )
    }
}
