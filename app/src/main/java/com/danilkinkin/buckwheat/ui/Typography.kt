package com.danilkinkin.buckwheat.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Tabular (fixed-width) figures keep money values from jittering while digits change.
 * Existing font features are preserved and repeated calls are no-ops.
 */
val TextStyle.tabularFigures: TextStyle
    get() = if (fontFeatureSettings?.contains("tnum") == true) {
        this
    } else {
        copy(fontFeatureSettings = listOfNotNull(fontFeatureSettings, "tnum").joinToString(", "))
    }

/** Font family for [font] at [weight]; shared by theme typography and font previews. */
fun appFontFamily(context: Context, font: AppFont, weight: Int = 500): FontFamily = when (font) {
    AppFont.SYSTEM -> FontFamily.SansSerif
    AppFont.SERIF -> FontFamily.Serif
    AppFont.MANROPE -> FontFamily(
        Font(
            "font/manrope_variable.ttf", context.assets,
            variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
        )
    )
}

fun typography(
    context: Context,
    font: AppFont = AppFont.MANROPE,
    size: TextSize = TextSize.DEFAULT,
): Typography {
    val families = mutableMapOf<Int, FontFamily>()
    fun family(weight: Int) = families.getOrPut(weight) { appFontFamily(context, font, weight) }

    fun style(weight: Int, points: Int, line: Int, numbers: Boolean = false) = TextStyle(
        fontFamily = family(weight),
        fontWeight = if (font == AppFont.MANROPE) null else FontWeight(weight),
        fontSize = (points * size.scale).sp,
        lineHeight = (line * size.scale).sp,
        fontFeatureSettings = if (numbers) "tnum" else null,
    )

    return Typography(
        displayLarge = style(700, 57, 64, numbers = true),
        displayMedium = style(750, 45, 52, numbers = true),
        displaySmall = style(650, 28, 36),
        headlineLarge = style(700, 36, 44),
        headlineMedium = style(700, 28, 36),
        headlineSmall = style(650, 24, 32),
        titleLarge = style(650, 22, 28, numbers = true),
        titleMedium = style(600, 16, 24, numbers = true),
        titleSmall = style(600, 14, 20),
        bodyLarge = style(500, 16, 24).tabularFigures,
        bodyMedium = style(500, 14, 20).tabularFigures,
        bodySmall = style(500, 12, 16).tabularFigures,
        labelLarge = style(600, 14, 20).tabularFigures,
        labelMedium = style(600, 12, 16).tabularFigures,
        labelSmall = style(500, 11, 16).tabularFigures,
    )
}

@Composable
fun FontCard(family: String, size: String, style: TextStyle) {
    Card(
        shape = CardDefaults.outlinedShape,
        colors = CardDefaults.outlinedCardColors(),
        modifier = Modifier.padding(8.dp),
    ) {
        Row(modifier = Modifier.padding(8.dp)) {
            Text(text = family, style = style)
            Text(text = size)
        }
    }
}

@Preview
@Composable
fun PreviewTypography() {
    BuckwheatTheme {
        Surface {
            Row {
                Column {
                    FontCard("Display", "L", MaterialTheme.typography.displayLarge)
                    FontCard("Display", "M", MaterialTheme.typography.displayMedium)
                    FontCard("Display", "S", MaterialTheme.typography.displaySmall)
                    FontCard("Headline", "L", MaterialTheme.typography.headlineLarge)
                    FontCard("Headline", "M", MaterialTheme.typography.headlineMedium)
                    FontCard("Headline", "S", MaterialTheme.typography.headlineSmall)
                    FontCard("Title", "L", MaterialTheme.typography.titleLarge)
                    FontCard("Title", "M", MaterialTheme.typography.titleMedium)
                    FontCard("Title", "S", MaterialTheme.typography.titleSmall)
                }
                Column {
                    FontCard("Body", "L", MaterialTheme.typography.bodyLarge)
                    FontCard("Body", "M", MaterialTheme.typography.bodyMedium)
                    FontCard("Body", "S", MaterialTheme.typography.bodySmall)
                    FontCard("Label", "L", MaterialTheme.typography.labelLarge)
                    FontCard("Label", "M", MaterialTheme.typography.labelMedium)
                    FontCard("Label", "S", MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
