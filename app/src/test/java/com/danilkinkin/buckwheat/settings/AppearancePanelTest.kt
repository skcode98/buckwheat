package com.danilkinkin.buckwheat.settings

import android.graphics.Bitmap
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.danilkinkin.buckwheat.R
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

    @Test fun previewIsLocalUntilApplyAndResetRestoresDefaults() {
        val applied = mutableListOf<Appearance>()
        compose.setContent {
            AppearancePanel(Appearance(), saving = false, failed = false) { applied.add(it) }
        }
        option(R.string.theme_dark).performScrollTo().performClick()
        option(R.string.appearance_ocean).performScrollTo().performClick()
        option(R.string.appearance_serif).performScrollTo().performClick()
        option(R.string.appearance_large).performScrollTo().performClick()
        option(R.string.appearance_roomy).performScrollTo().performClick()
        assertEquals(0, applied.size)
        option(R.string.apply).assertIsDisplayed().performClick()
        assertEquals(Appearance(ThemeMode.NIGHT, Accent.OCEAN, AppFont.SERIF, TextSize.LARGE, LayoutSpacing.ROOMY), applied.single())
        option(R.string.appearance_reset).performClick()
        option(R.string.appearance_preview).assertIsDisplayed()
        option(R.string.apply).performClick()
        assertEquals(Appearance(), applied.last())
        option(R.string.theme_light).performScrollTo().performClick()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val path = File("build/reports/compact-ui/appearance.png")
        path.parentFile.mkdirs()
        path.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun settingsGroupRevealsItemsOnDemand() {
        compose.setContent {
            BuckwheatTheme {
                SettingsGroup("Group", "Details", R.drawable.ic_settings, searching = false) {
                    Text("Item")
                }
            }
        }
        compose.onNodeWithText("Item").assertDoesNotExist()
        compose.onNodeWithText("Group").performClick()
        compose.onNodeWithText("Item").assertIsDisplayed()
        compose.onNodeWithText("Group").performClick()
        compose.onNodeWithText("Item").assertDoesNotExist()
    }
}
