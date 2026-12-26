package com.danilkinkin.buckwheat.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.base.TextFieldWithPaddings
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import com.danilkinkin.buckwheat.util.visualTransformationAsCurrency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w320dp-h640dp")
class EditorAmountAlignmentTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun currencyAndDigitsStayCenteredAsTheAmountChanges() {
        val amount = mutableStateOf("66666")
        val previous = NumberDisplayConfig.maskAmounts
        try {
            NumberDisplayConfig.maskAmounts = false
            compose.setContent {
                BuckwheatTheme {
                    Box(Modifier.size(320.dp, 104.dp).testTag("editor")) {
                        val currency = ExtendCurrency.getInstance("₹")
                        TextFieldWithPaddings(
                            value = amount.value,
                            onChangeValue = {},
                            currency = currency,
                            visualTransformation = visualTransformationAsCurrency(
                                LocalContext.current, currency, Color.Gray,
                            ),
                        )
                    }
                }
            }
            for (value in listOf("66666", "9", "12345678.90")) {
                compose.runOnIdle { amount.value = value }
                val editor = compose.onNodeWithTag("editor").fetchSemanticsNode().boundsInRoot
                val symbol = compose.onNodeWithText("₹", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                val digits = compose.onNodeWithTag("amountDigits", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                assertTrue(symbol.left > editor.left && symbol.right < digits.left)
                assertTrue(digits.width > 0 && digits.right < editor.right)
                assertEquals(editor.center.x, (symbol.left + digits.right) / 2f, 1f)
                assertEquals(editor.center.y, digits.center.y, 1f)
            }
        } finally {
            NumberDisplayConfig.maskAmounts = previous
        }
    }
}
