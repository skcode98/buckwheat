package com.danilkinkin.buckwheat.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.edit
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.profileBackgroundColors
import com.danilkinkin.buckwheat.data.ProfileSettings
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.keyboard.AssistantShortcut
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w320dp-h640dp")
class CompactControlsTest {
    @get:Rule val compose = createComposeRule()

    private fun label(id: Int, vararg args: Any) =
        RuntimeEnvironment.getApplication().getString(id, *args)

    @Test
    fun profileCardShowsTheEditorChoicesAndOpensTheSheet() {
        var edits = 0
        compose.setContent {
            BuckwheatTheme {
                ProfileSummary(
                    ProfileSettings(
                        name = "Sam",
                        avatarId = 2,
                        backgroundColor = profileBackgroundColors[1],
                    ),
                    onEdit = { edits++ },
                )
            }
        }
        compose.onNodeWithText("Sam").assertIsDisplayed().performClick()
        compose.onNodeWithText(label(R.string.profile_on_device)).assertIsDisplayed()
        assertEquals(1, edits)
    }

    @Test
    fun profileEditorSavesNamePictureAndColorTogether() {
        val context = RuntimeEnvironment.getApplication()
        runBlocking { context.settingsDataStore.edit { it.clear() } }
        var closed = false
        compose.setContent {
            BuckwheatTheme {
                ProfileEditorSheet(
                    initial = ProfileSettings(name = "Sam"),
                    onClose = { closed = true },
                )
            }
        }
        compose.onNode(hasSetTextAction()).assertTextContains("Sam")
            .performTextReplacement("Alex")
        compose.onNodeWithContentDescription(label(R.string.settings_profile_color_cd, 1))
            .performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(label(R.string.settings_profile_color_cd, 1))
            .assertIsSelected()
        compose.onNodeWithContentDescription(label(R.string.settings_profile_avatar_cd, 1))
            .performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(label(R.string.settings_profile_save)).performClick()
        compose.waitUntil(5_000) { closed }
        val stored = runBlocking { SettingsRepository(context).getProfile().first() }
        assertEquals("Alex", stored.name)
        assertEquals(1, stored.avatarId)
        assertEquals(profileBackgroundColors[1], stored.backgroundColor)
    }

    @Test
    fun filtersAreHiddenUntilRequestedAndCanBeCleared() {
        var applied = HistoryFilterValues()
        compose.setContent {
            var filters by remember { mutableStateOf(applied) }
            BuckwheatTheme {
                HistoryFilterButton(filters, listOf("Food", "Travel")) { value ->
                    applied = value
                    filters = value
                }
            }
        }
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithContentDescription(label(R.string.history_filter_cd)).performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("12,50")
        compose.onAllNodes(hasSetTextAction())[1].performTextInput("100")
        compose.onAllNodes(hasSetTextAction())[2].performTextInput("coffee")
        compose.onNodeWithText(label(R.string.apply)).performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        assertEquals("12,50", applied.minAmount)
        assertEquals("100", applied.maxAmount)
        assertEquals("coffee", applied.tagWords)
        compose.onNodeWithContentDescription(label(R.string.history_filter_cd)).performClick()
        compose.onNodeWithText(label(R.string.history_filter_clear_all)).performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        assertEquals(HistoryFilterValues(), applied)
    }

    @Test
    fun assistantShortcutHasAnAccessibleAction() {
        var clicks = 0
        compose.setContent {
            BuckwheatTheme {
                // The shortcut keeps one stable size (icon + label) in every state,
                // so the same labelled button stays clickable while listening too.
                AssistantShortcut {
                    clicks++
                }
            }
        }
        compose.onNodeWithText(label(R.string.local_ai_chat_title)).assertIsDisplayed().performClick()
        compose.onNodeWithText(label(R.string.local_ai_chat_title)).assertIsDisplayed().performClick()
        assertEquals(2, clicks)
    }
}
