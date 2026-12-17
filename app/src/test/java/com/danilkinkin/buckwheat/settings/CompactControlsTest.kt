package com.danilkinkin.buckwheat.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.keyboard.AssistantShortcut
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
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

    private fun label(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Test
    fun profileOnlySavesAfterConfirmation() {
        val saves = mutableListOf<String>()
        compose.setContent {
            BuckwheatTheme { ProfileSummary("Sam") { saves.add(it) } }
        }
        compose.onNodeWithText("Sam").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithContentDescription(label(R.string.edit)).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Discard")
        compose.onNodeWithText(label(R.string.cancel)).performClick()
        assertEquals(emptyList<String>(), saves)
        compose.onNodeWithContentDescription(label(R.string.edit)).performClick()
        compose.onNode(hasSetTextAction()).assertTextContains("Sam").performTextReplacement("Alex")
        compose.onNodeWithText(label(R.string.apply)).performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        assertEquals(listOf("Alex"), saves)
    }

    @Test
    fun amountFiltersAreHiddenUntilRequestedAndCanBeCleared() {
        var applied = "" to ""
        compose.setContent {
            var range by remember { mutableStateOf(applied) }
            BuckwheatTheme {
                HistoryAmountFilter(range.first, range.second) { min, max ->
                    applied = min to max
                    range = applied
                }
            }
        }
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithContentDescription(label(R.string.history_amount_filter)).performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("12,50")
        compose.onAllNodes(hasSetTextAction())[1].performTextInput("100")
        compose.onNodeWithText(label(R.string.apply)).performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        assertEquals("12,50" to "100", applied)
        compose.onNodeWithContentDescription(label(R.string.history_amount_filter)).performClick()
        compose.onNodeWithText(label(R.string.history_clear_filter)).performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        assertEquals("" to "", applied)
    }

    @Test
    fun assistantShortcutHasAnAccessibleAction() {
        var clicks = 0
        compose.setContent {
            var compact by remember { mutableStateOf(false) }
            BuckwheatTheme {
                AssistantShortcut(compact) {
                    clicks++
                    compact = true
                }
            }
        }
        compose.onNodeWithText(label(R.string.local_ai_chat_title)).assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription(label(R.string.local_ai_chat_title))
            .assertIsDisplayed().performClick()
        assertEquals(2, clicks)
    }
}
