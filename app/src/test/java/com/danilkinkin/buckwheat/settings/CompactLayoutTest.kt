package com.danilkinkin.buckwheat.settings

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.agent.settings.ChatHeader
import com.danilkinkin.buckwheat.agent.settings.MessageBubble
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.data.ProfileSettings
import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.entities.AgentMessageRole
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rUS-w320dp-h640dp-xhdpi")
class CompactLayoutTest {
    @get:Rule val compose = createComposeRule()

    private fun preview(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val output = File("build/reports/compact-ui/$name.png")
        output.parentFile.mkdirs()
        output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun longChatTitleFitsBetweenActionsAndMessagesKeepTheirGutter() {
        val title = "Comparing spending across the last two months"
        val question = "Where did I spend the most last month?"
        val answer = "Groceries were your biggest category last month."
        compose.setContent {
            BuckwheatTheme(darkTheme = true) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.width(320.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        ChatHeader(title, stringResource(R.string.local_ai_model_ready), {}, {})
                        MessageBubble(AgentMessage(conversationId = 1L, role = AgentMessageRole.USER, content = question), "Alex Kim")
                        MessageBubble(AgentMessage(conversationId = 1L, role = AgentMessageRole.ASSISTANT, content = answer))
                    }
                }
            }
        }
        val header = compose.onNodeWithText(title).assertIsDisplayed().getUnclippedBoundsInRoot()
        val actions = compose.onAllNodes(hasClickAction())
        assertTrue(header.left >= actions[0].getUnclippedBoundsInRoot().right)
        assertTrue(header.right <= actions[1].getUnclippedBoundsInRoot().left)
        val avatar = compose.onNodeWithText("AK").assertIsDisplayed().getUnclippedBoundsInRoot()
        val user = compose.onNodeWithText(question).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(user.right < avatar.left)
        compose.onNodeWithText(answer).assertIsDisplayed()
        preview("chat")
    }

    @Test
    fun searchStartsWithOnlyOneFieldAndLeavesRoomForHistory() {
        compose.setContent {
            BuckwheatTheme(darkTheme = false) {
                Surface(modifier = Modifier.width(320.dp)) {
                    HistorySearchControls("", {}, HistoryFilterValues(), {}, emptyList())
                }
            }
        }
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
        val bounds = compose.onRoot().getUnclippedBoundsInRoot()
        val height = bounds.bottom - bounds.top
        assertTrue("Search header took $height", height <= 136.dp)
        preview("search")
    }

    @Test
    fun longProfileNameLeavesRoomForEdit() {
        val name = "Alexandra Morgan Williams"
        compose.setContent {
            BuckwheatTheme(darkTheme = false) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.width(320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SheetHeading(stringResource(R.string.settings_title))
                        ProfileSummary(ProfileSettings(name = name)) {}
                        TextRow(
                            text = stringResource(R.string.theme_label),
                            icon = painterResource(R.drawable.ic_settings),
                            endCaption = stringResource(R.string.theme_system),
                        )
                        TextRow(
                            text = stringResource(R.string.app_lock_title),
                            description = stringResource(R.string.app_lock_description),
                            icon = painterResource(R.drawable.ic_lock),
                            endIcon = painterResource(R.drawable.ic_arrow_right),
                        )
                    }
                }
            }
        }
        val nameBounds = compose.onNodeWithText(name, useUnmergedTree = true)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        val edit = compose.onNodeWithTag(PROFILE_EDIT_ICON_TAG, useUnmergedTree = true)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(nameBounds.right < edit.left)
        preview("profile")
    }

    @Test
    fun captureSourceCardFitsCompactWidth() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.setContent {
            BuckwheatTheme(darkTheme = false) {
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.width(320.dp)) {
                    CaptureSourceCard(
                        listenerEnabled = true,
                        autoCaptureEnabled = true,
                        pendingCount = 12,
                        onConnect = {},
                        onRecheck = {},
                        onInspect = {},
                        onDisconnect = {},
                    )
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.capture_source_title)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.capture_source_stats_parsed)).assertIsDisplayed()
        compose.onNodeWithText("12").assertIsDisplayed()
        preview("capture-source")
    }

    @Test
    fun captureRetentionRowFitsCompactWidth() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.setContent {
            BuckwheatTheme(darkTheme = false) {
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.width(320.dp)) {
                    CaptureRetentionSetting(retentionDays = 30, onRetentionChange = {})
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.capture_retention_title)).assertIsDisplayed()
        compose.onNodeWithText(
            context.resources.getQuantityString(R.plurals.days_count, 30, 30),
        ).assertIsDisplayed()
        preview("capture-retention")
    }
}
