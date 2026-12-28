package com.danilkinkin.buckwheat.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.settings.FeedbackPreferences
import com.danilkinkin.buckwheat.settings.CardLayout
import com.danilkinkin.buckwheat.settings.HOME_CARD_DEFAULT_ORDER

/**
 * Feedback preferences for the current composition.
 *
 * Read by the keyboard (keyboard-specific switches, start mode) and by the settings rows.
 * Defaults match the pre-setting behaviour when no provider is present (previews).
 */
val LocalFeedbackPreferences = compositionLocalOf { FeedbackPreferences() }
val LocalCompactHome = compositionLocalOf { false }
val LocalSplitSpendNotes = compositionLocalOf { true }
val LocalTransactionNotesEnabled = compositionLocalOf { true }
val LocalHomeLayout = compositionLocalOf { CardLayout.defaultLayout(HOME_CARD_DEFAULT_ORDER) }

// The enable gesture happens while the previous preference still gates haptics.
internal val LocalHapticPreview = compositionLocalOf<() -> Unit> { {} }

/**
 * Provides [LocalFeedbackPreferences] and gates every [LocalHapticFeedback] call through
 * the global haptics switch.
 *
 * The delegate is the platform implementation, so Android system settings (for example
 * "touch feedback" being disabled) still decide what actually happens. Wrapping the
 * composition local means existing call sites keep working unchanged while the global
 * toggle applies app-wide. Keyboard-specific switches are applied in the keyboard itself.
 */
@Composable
fun ProvideFeedbackPreferences(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val preferences by remember { repository.getFeedbackPreferences() }
        .collectAsStateWithLifecycle(initialValue = FeedbackPreferences())
    val systemHaptics = LocalHapticFeedback.current
    val compact by remember { repository.compactShortcuts() }.collectAsStateWithLifecycle(initialValue = false)
    val splitNotes by remember { repository.splitSpendNotes() }.collectAsStateWithLifecycle(initialValue = true)
    val notesEnabled by remember { repository.transactionNotesEnabled() }.collectAsStateWithLifecycle(initialValue = true)
    val home by remember { repository.getHomeCardsLayout() }
        .collectAsStateWithLifecycle(initialValue = CardLayout.defaultLayout(HOME_CARD_DEFAULT_ORDER))
    val haptics = remember(systemHaptics, preferences.hapticsEnabled) {
        GatedHapticFeedback(systemHaptics, preferences.hapticsEnabled)
    }
    CompositionLocalProvider(
        LocalFeedbackPreferences provides preferences,
        LocalHomeLayout provides home,
        LocalCompactHome provides compact,
        LocalSplitSpendNotes provides (notesEnabled && splitNotes),
        LocalTransactionNotesEnabled provides notesEnabled,
        LocalHapticPreview provides { systemHaptics.performHapticFeedback(HapticFeedbackType.LongPress) },
        LocalHapticFeedback provides haptics,
        content = content,
    )
}

/** Delegates to the platform haptics only while [enabled] is true. */
private class GatedHapticFeedback(
    private val delegate: HapticFeedback,
    private val enabled: Boolean,
) : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        if (enabled) delegate.performHapticFeedback(hapticFeedbackType)
    }
}
