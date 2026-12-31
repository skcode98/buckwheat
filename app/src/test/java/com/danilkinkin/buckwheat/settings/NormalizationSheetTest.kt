package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.util.NameUsage
import com.danilkinkin.buckwheat.util.buildNormalizationGroups
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w320dp-h640dp-xhdpi")
class NormalizationSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test fun batchNeedsConfirmationAndCancelDoesNotWrite() {
        var applied = 0
        compose.setContent {
            BuckwheatTheme {
                Box(Modifier.size(320.dp, 600.dp)) {
                    NormalizationContent(
                        NormalizationUiState(tagGroups = buildNormalizationGroups(listOf(NameUsage("milk"), NameUsage("Milk")))),
                        onRefresh = {}, onExact = { applied++ }, onApply = { _, _, _ -> applied++ },
                    )
                }
            }
        }
        compose.onNodeWithText("Fix capitalization and spacing").performClick()
        compose.onNodeWithText("Confirm merge").assertIsDisplayed()
        assertEquals(0, applied)
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(0, applied)
        compose.onNodeWithText("Fix capitalization and spacing").performClick()
        compose.onNode(hasText("Apply") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(1, applied)
    }

    @Test fun allLongTargetsRemainReachableOnNarrowScreen() {
        val names = listOf("monthly grocery shopping", "Monthly Grocery Shopping", "MONTHLY GROCERY SHOPPING",
            "Monthly grocery shopping", "monthly GROCERY shopping")
        var applied = 0
        compose.setContent {
            BuckwheatTheme {
                Box(Modifier.size(320.dp, 600.dp)) {
                    NormalizationContent(
                        NormalizationUiState(tagGroups = buildNormalizationGroups(names.map { NameUsage(it) })),
                        onRefresh = {}, onExact = {}, onApply = { _, _, _ -> applied++ },
                    )
                }
            }
        }
        compose.onAllNodesWithText(names.last(), substring = false).onFirst().performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Apply").performScrollTo().performClick()
        compose.onNodeWithText("Confirm merge").assertIsDisplayed()
        compose.onNodeWithText("Merge these names into ${names.last()}?", substring = true).assertIsDisplayed()
        compose.onNode(hasText("Apply") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(1, applied)
    }
}
