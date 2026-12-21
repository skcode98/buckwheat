package com.danilkinkin.buckwheat.billbreakdown.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.billbreakdown.BillUiState
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillDraft
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillItemDraft
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import java.io.File
import java.math.BigDecimal
import java.util.Date
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// Visual checks for the bill sheets: compact width, light + dark, and that the
// From/To chip opens the app calendar instead of the platform date dialog.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rUS-w320dp-h640dp-xhdpi")
class BillUiTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun preview(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val output = File("build/reports/bill-ui/$name.png")
        output.parentFile?.mkdirs()
        output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val sampleError = "Vision model failed on this receipt"

    private val sampleState = BillUiState(
        draft = BillDraft(
            merchantName = "Sample Market",
            billDate = Date(),
            extractedTotal = BigDecimal("42.50"),
            subtotal = null,
            taxTotal = null,
            discountTotal = null,
            items = listOf(
                BillItemDraft(
                    itemName = "Milk",
                    unitPrice = BigDecimal("12.50"),
                    lineTotal = BigDecimal("12.50"),
                    suggestedCategory = "Food",
                ),
                BillItemDraft(
                    itemName = "Bread",
                    unitPrice = BigDecimal("30.00"),
                    lineTotal = BigDecimal("30.00"),
                    confidenceScore = 0.2,
                ),
            ),
        ),
        error = sampleError,
    )

    @Test
    fun reviewFitsCompactWidthInLightAndDark() {
        var dark by mutableStateOf(false)
        compose.setContent {
            BuckwheatTheme(darkTheme = dark) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                        BillReviewScreen(
                            state = sampleState,
                            onMerchantChange = {},
                            onDateChange = {},
                            onItemName = { _, _ -> },
                            onItemAmount = { _, _ -> },
                            onItemCategory = { _, _ -> },
                            onRemoveItem = {},
                            onAddItem = {},
                            onPreviewImage = {},
                            onSave = {},
                            onSaveVerify = {},
                            onDiscard = {},
                            onAttach = {},
                        )
                    }
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.bill_sheet_title)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.bill_merchant)).assertIsDisplayed()
        preview("review-light-top")
        compose.onAllNodesWithText(context.getString(R.string.bill_item_amount))[0]
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.bill_save))
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.bill_save_verify))
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.bill_discard))
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(sampleError).performScrollTo().assertIsDisplayed()
        preview("review-light")

        compose.runOnIdle { dark = true }
        compose.waitForIdle()
        compose.onNodeWithText(sampleError).assertIsDisplayed()
        preview("review-dark")
    }

    @Test
    fun dateChipOpensAppCalendarAndClearIconClears() {
        var cleared by mutableStateOf(false)
        compose.setContent {
            BuckwheatTheme {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.width(320.dp).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BillFilterRow {
                            DateFilterChip(
                                label = context.getString(R.string.bill_items_from),
                                value = Date(),
                                onPick = {},
                                onClear = { cleared = true },
                            )
                        }
                    }
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.bill_items_from), substring = true)
            .assertIsDisplayed()
        preview("date-chip")
        compose.onNodeWithContentDescription(context.getString(R.string.bill_clear_date))
            .performClick()
        compose.runOnIdle { assertTrue(cleared) }

        compose.onNodeWithText(context.getString(R.string.bill_items_from), substring = true)
            .performClick()
        compose.onNodeWithText(context.getString(R.string.change_date)).assertIsDisplayed()
    }

    @Test
    fun categoryChipOpensDropdown() {
        compose.setContent {
            BuckwheatTheme {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    BillCategoryMenu(
                        category = null,
                        options = listOf("Food", "Transport"),
                        onSelect = {},
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                    )
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.bill_none)).performClick()
        compose.onNodeWithText("Food").assertIsDisplayed()
        compose.onNodeWithText("Transport").assertIsDisplayed()
    }
}
