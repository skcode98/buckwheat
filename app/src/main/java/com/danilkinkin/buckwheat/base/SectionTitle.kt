package com.danilkinkin.buckwheat.base

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

/**
 * Section heading shared by settings screens and analytics sheets.
 * Style, colour and padding stay at the call site so each screen keeps its
 * own rhythm; the component only centralises the semantics of the heading.
 */
@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleSmall,
    color: Color = Color.Unspecified,
) {
    Text(text = text, style = style, color = color, modifier = modifier)
}
