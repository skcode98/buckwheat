package com.danilkinkin.buckwheat.base

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphIntrinsics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.editor.calcAdaptiveFont
import com.danilkinkin.buckwheat.ui.colorOnEditor
import com.danilkinkin.buckwheat.util.numberFormat
import java.math.BigDecimal

@Composable
fun TextFieldWithPaddings(
    value: String = "",
    onChangeValue: (output: String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(horizontal = 32.dp),
    cursorBrush: Brush = SolidColor(MaterialTheme.colorScheme.primary),
    currency: ExtendCurrency? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    focusRequester: FocusRequester = remember { FocusRequester() },
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val symbol = currency?.takeIf { value.isNotEmpty() }?.let {
        numberFormat(
            context, BigDecimal.ZERO, currency = it, maximumFractionDigits = 0,
            minimumFractionDigits = 0, exact = true,
        ).filterNot { char -> char.isDigit() }.trim()
    }.orEmpty()
    val digits = visualTransformation.filter(AnnotatedString(value)).text.text
    val gap = if (symbol.isEmpty()) 0.dp else 6.dp

    BoxWithConstraints(Modifier.fillMaxSize().padding(contentPadding)) {
        // Fit the grouped display string, including separators and room for the caret.
        val fontSize = calcAdaptiveFont(
            height = constraints.maxHeight.toFloat(),
            width = constraints.maxWidth - with(density) { (gap + 2.dp).toPx() },
            maxFontSize = 80.sp,
            minFontSize = 26.sp,
            text = symbol + digits.ifEmpty { "0" },
        )
        val style = MaterialTheme.typography.displayLarge.copy(
            fontSize = fontSize, lineHeight = fontSize, color = colorOnEditor,
            textAlign = TextAlign.Center,
        )
        val digitWidth = ParagraphIntrinsics(
            text = digits, style = style, density = density,
            fontFamilyResolver = LocalFontFamilyResolver.current,
        ).maxIntrinsicWidth
        val fieldWidth = with(density) { digitWidth.toDp() } + 2.dp

        BasicTextField(
            value = TextFieldValue(value, TextRange(value.length)),
            onValueChange = { if (it.text != value) onChangeValue(it.text) },
            textStyle = style,
            singleLine = true,
            cursorBrush = cursorBrush,
            visualTransformation = visualTransformation,
            modifier = Modifier.fillMaxSize().focusRequester(focusRequester),
            decorationBox = { input ->
                // Center the pair as one unit. Only the digits can scroll on overflow.
                Row(
                    modifier = Modifier.fillMaxSize().wrapContentHeight(Alignment.CenterVertically),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (symbol.isNotEmpty()) {
                        Text(
                            text = symbol,
                            style = style.copy(fontSize = fontSize * 0.5f, lineHeight = fontSize * 0.5f),
                            maxLines = 1,
                            modifier = Modifier.alignByBaseline().padding(end = gap),
                        )
                    }
                    Box(Modifier.width(fieldWidth).alignByBaseline().testTag("amountDigits")) { input() }
                }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                showKeyboardOnFocus = false,
            ),
        )
    }
}

data class Size(val width: Int, val height: Int)
