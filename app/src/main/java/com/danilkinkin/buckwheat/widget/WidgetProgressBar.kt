package com.danilkinkin.buckwheat.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.glance.GlanceComposable
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.unit.ColorProvider
import kotlin.math.roundToInt

/**
 * Thin rounded progress bar shared by the widgets.
 *
 * Glance 1.1.1 has no canvas composables, so the bar is drawn into a bitmap at composition
 * time and stretched with [ContentScale.FillBounds] - the same technique as the chart, ring
 * and category pills. [fraction] is clamped to 0..1 and fills from the left.
 */
@Composable
@GlanceComposable
fun WidgetProgressBar(
    fraction: Float,
    fillColor: ColorProvider,
    trackColor: ColorProvider,
    modifier: GlanceModifier = GlanceModifier,
    height: Dp = 4.dp,
) {
    val context = LocalContext.current
    Image(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        provider = ImageProvider(
            drawProgressBarBitmap(
                context = context,
                widthDp = 280f,
                heightDp = height.value,
                fraction = fraction,
                fillColor = fillColor.getColor(context),
                trackColor = trackColor.getColor(context),
            )
        ),
        contentScale = ContentScale.FillBounds,
        contentDescription = null,
    )
}

internal fun drawProgressBarBitmap(
    context: Context,
    widthDp: Float,
    heightDp: Float,
    fraction: Float,
    fillColor: Color,
    trackColor: Color,
): Bitmap {
    val density = context.resources.displayMetrics.density
    val width = (widthDp * density).roundToInt().coerceAtLeast(1)
    val height = (heightDp * density).roundToInt().coerceAtLeast(1)
    val bitmap = createBitmap(width, height)
    val canvas = Canvas(bitmap)
    val radius = height / 2f

    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = trackColor.toArgb()
    }
    canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, trackPaint)

    val fillWidth = width.toFloat() * fraction.coerceIn(0f, 1f)
    if (fillWidth > 0f) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillColor.toArgb()
        }
        canvas.drawRoundRect(0f, 0f, fillWidth, height.toFloat(), radius, radius, fillPaint)
    }

    return bitmap
}
