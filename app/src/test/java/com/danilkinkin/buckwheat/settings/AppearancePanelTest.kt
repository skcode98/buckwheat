package com.danilkinkin.buckwheat.settings

import android.graphics.Bitmap
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.editor.account.RoutePicker
import com.danilkinkin.buckwheat.ui.*
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rUS-w320dp-h640dp-xhdpi")
class AppearancePanelTest {
    @get:Rule val compose = createComposeRule()

    private fun option(id: Int) =
        compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(id))

    @Test fun routePickerSelectsMethodFromSecondBank() {
        val banks = listOf(
            Account("First bank", AccountType.BANK).apply { id = 1 },
            Account("Second bank", AccountType.BANK).apply { id = 2 },
        )
        var chosen: Pair<Long, String?>? = null
        compose.setContent {
            BuckwheatTheme {
                RoutePicker(banks, 1L, "DIRECT", {}) { account, method -> chosen = account to method }
            }
        }
        compose.onNodeWithText("Second bank").performScrollTo().performClick()
        compose.onNodeWithText("UPI").performScrollTo().performClick()
        assertEquals(2L to "UPI", chosen)
    }

    @Test fun controlsPreviewAndCollapsingSectionsKeepPendingStyle() {
        val applied = mutableListOf<Appearance>()
        compose.setContent {
            AppearancePanel(Appearance(mode = ThemeMode.NIGHT, size = TextSize.LARGE), false, false) {
                applied.add(it)
            }
        }
        option(R.string.preview_controls).assertDoesNotExist()
        option(R.string.style_presets).performScrollTo().performClick()
        option(R.string.preview_controls).performScrollTo().performClick()
        option(R.string.preview_pressed).assertExists()
        option(R.string.style_dark).performScrollTo().performClick()
        option(R.string.style_presets).performScrollTo().performClick()
        option(R.string.style_dark).assertExists()
        option(R.string.style_customize).assertDoesNotExist()
        option(R.string.apply).performClick()
        assertEquals(ControlStyle.DARK, applied.single().buttonStyle)
    }

    @Test fun notificationPickerJumpsToDuePayments() {
        compose.setContent { BuckwheatTheme { NotificationSamples() } }
        option(R.string.alert_picker).performClick()
        option(R.string.recurring_due_notification_title).performClick()
        option(R.string.recurring_due_notification_title).assertIsDisplayed()
        option(R.string.daily_reminder_notification_title).assertDoesNotExist()
    }

    @Test fun presetCanBeOverriddenBeforeApply() {
        val applied = mutableListOf<Appearance>()
        compose.setContent { AppearancePanel(Appearance(), false, false) { applied.add(it) } }
        option(R.string.style_presets).performScrollTo().performClick()
        option(R.string.style_dark).performScrollTo().performClick()
        option(R.string.style_customize).performScrollTo().performClick()
        val outline = RuntimeEnvironment.getApplication().getString(R.string.style_outline)
        compose.onAllNodesWithText(outline)[2].performScrollTo().performClick()
        option(R.string.apply).performClick()
        assertEquals(Appearance(iconStyle = ControlStyle.DARK, buttonStyle = ControlStyle.OUTLINE), applied.single())
        option(R.string.appearance_reset).performClick()
        option(R.string.apply).assertIsNotEnabled()
    }

    @Test fun notificationSamplesOpenAndCloseWithoutAnAccount() {
        compose.setContent { BuckwheatTheme { NotificationSamples() } }
        option(R.string.daily_reminder_notification_title).performClick()
        option(R.string.preview_back).assertExists().performClick()
        option(R.string.preview_next).performClick()
        option(R.string.recurring_due_notification_title).assertExists()
        repeat(7) { option(R.string.preview_next).performClick() }
        option(R.string.daily_reminder_notification_title).assertExists()
        option(R.string.preview_previous).performClick()
        option(R.string.auto_export_notify_title).performClick()
        option(R.string.notification_detail_file).assertExists()
    }

    @Test fun previewIsLocalUntilApplyAndResetRestoresDefaults() {
        val applied = mutableListOf<Appearance>()
        compose.setContent {
            AppearancePanel(Appearance(), saving = false, failed = false) { applied.add(it) }
        }
        // Live preview shows sample content (chip, amount, row), not just a caption.
        option(R.string.appearance_preview).assertIsDisplayed()
        option(R.string.safe_to_spend_label).assertIsDisplayed()
        option(R.string.appearance_preview_coffee).assertIsDisplayed()
        // Nothing dirty yet: Apply is a no-op until a choice changes.
        option(R.string.apply).assertIsNotEnabled()
        option(R.string.theme_dark).assertDoesNotExist()
        option(R.string.look_theme).performScrollTo().performClick()
        option(R.string.theme_dark).performScrollTo().performClick()
        option(R.string.appearance_ocean).performScrollTo().performClick()
        option(R.string.look_type).performScrollTo().performClick()
        option(R.string.theme_dark).assertDoesNotExist()
        option(R.string.appearance_serif).performScrollTo().performClick()
        option(R.string.appearance_large).performScrollTo().performClick()
        option(R.string.look_layout).performScrollTo().performClick()
        option(R.string.appearance_roomy).performScrollTo().performClick()
        // Card corners precede the independent button corner selector.
        val rounded = RuntimeEnvironment.getApplication().getString(R.string.appearance_corner_rounded)
        compose.onAllNodesWithText(rounded)[0].performScrollTo().performClick()
        option(R.string.appearance_comfortable).performScrollTo().performClick()
        option(R.string.look_keyboard).performScrollTo().performClick()
        option(R.string.appearance_key_shape_pill).performScrollTo().performClick()
        option(R.string.appearance_tall).performScrollTo().performClick()
        option(R.string.look_access).performScrollTo().performClick()
        option(R.string.appearance_amoled_help).performScrollTo().performClick()
        option(R.string.appearance_high_contrast_help).performScrollTo().performClick()
        option(R.string.appearance_reduce_motion_help).performScrollTo().performClick()
        assertEquals(0, applied.size)
        option(R.string.apply).assertIsDisplayed().performClick()
        assertEquals(
            Appearance(
                mode = ThemeMode.NIGHT,
                accent = Accent.OCEAN,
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
            ),
            applied.single(),
        )
        option(R.string.appearance_reset).performClick()
        option(R.string.appearance_preview).assertIsDisplayed()
        // Reset is back at the saved (default) look, so Apply has nothing left to do.
        option(R.string.apply).assertIsNotEnabled()
        option(R.string.look_theme).performScrollTo().performClick()
        option(R.string.theme_dark).performScrollTo().performClick()
        option(R.string.apply).assertIsEnabled().performClick()
        assertEquals(Appearance(mode = ThemeMode.NIGHT), applied.last())
        option(R.string.theme_light).performScrollTo().performClick()
        option(R.string.look_theme).performScrollTo().performClick()
        option(R.string.appearance_preview).performScrollTo()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val path = File("build/reports/compact-ui/appearance.png")
        path.parentFile.mkdirs()
        path.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun settingsGroupRevealsItemsOnDemand() {
        var opened = 0
        var searching by mutableStateOf(false)
        compose.setContent {
            BuckwheatTheme {
                SettingsGroup(
                    "Group",
                    "Details",
                    R.drawable.ic_settings,
                    searching = searching,
                    onOpen = { opened++ },
                ) {
                    Text("Item")
                }
            }
        }
        // A group is a page opener now: its rows stay off the main settings list.
        compose.onNodeWithText("Item").assertDoesNotExist()
        compose.onNodeWithText("Group").performClick()
        assertEquals(1, opened)
        compose.onNodeWithText("Item").assertDoesNotExist()
        // While searching, matching rows render inline instead of a page.
        compose.runOnIdle { searching = true }
        compose.onNodeWithText("Item").assertIsDisplayed()
    }
}
