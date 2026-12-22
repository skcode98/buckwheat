package com.danilkinkin.buckwheat.settings

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.widget.category.CategoryWidgetDesign
import com.danilkinkin.buckwheat.widget.voice.VoiceWidgetDesign
import java.text.NumberFormat
import kotlin.math.roundToInt

/**
 * Which home-screen widget a live in-app preview illustrates.
 */
enum class WidgetPreviewKind { MINIMAL, EXTEND, VOICE, CATEGORY }

/**
 * Footprint the preview is simulating: the real widgets are resizable, so the picker shows
 * the same mockup small, medium and large instead of one fixed size. Single-letter labels
 * stay locale-neutral.
 */
enum class WidgetPreviewSize(val label: String) { SMALL("S"), MEDIUM("M"), LARGE("L") }

/**
 * Animated, data-shaped mockup of a home-screen widget for the in-app widget picker.
 *
 * The real widgets are RemoteViews: they cannot animate or host live graphs on the launcher.
 * This preview is plain Compose, so it can show what the widget will look like and how it
 * behaves (budget counting up, pills filling, the mic listening) instead of a static,
 * locale-baked drawable.
 */
@Composable
fun WidgetPreview(
    kind: WidgetPreviewKind,
    modifier: Modifier = Modifier,
    size: WidgetPreviewSize = WidgetPreviewSize.MEDIUM,
) {
    when (kind) {
        WidgetPreviewKind.MINIMAL -> MinimalWidgetPreview(size, modifier)
        WidgetPreviewKind.EXTEND -> ExtendWidgetPreview(size, modifier)
        WidgetPreviewKind.VOICE -> VoiceWidgetPreview(size, modifier)
        WidgetPreviewKind.CATEGORY -> CategoryWidgetPreview(size, modifier)
    }
}

/** Runs a one-shot entrance animation: false on first composition, true right after. */
@Composable
private fun rememberStarted(): Boolean {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    return started
}

@Composable
private fun MinimalWidgetPreview(size: WidgetPreviewSize, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(28.dp)
    val colors = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "minimal")
    val pulse by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse",
    )

    Row(
        modifier = modifier
            .size(
                width = when (size) {
                    WidgetPreviewSize.SMALL -> 120.dp
                    WidgetPreviewSize.MEDIUM -> 180.dp
                    WidgetPreviewSize.LARGE -> 240.dp
                },
                height = 56.dp,
            )
            .shadow(8.dp, shape)
            .clip(shape)
            .background(colors.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (size != WidgetPreviewSize.SMALL) {
            Text(
                text = stringResource(R.string.add_spent_short),
                color = colors.onSurface,
                fontWeight = FontWeight.Medium,
                fontSize = if (size == WidgetPreviewSize.MEDIUM) 14.sp else 16.sp,
            )
            Spacer(Modifier.width(6.dp))
        }
        Icon(
            modifier = Modifier.size(22.dp),
            painter = painterResource(R.drawable.ic_add),
            contentDescription = null,
            tint = colors.primary.copy(alpha = pulse),
        )
    }
}

@Composable
private fun ExtendWidgetPreview(size: WidgetPreviewSize, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(28.dp)
    val colors = MaterialTheme.colorScheme
    val started = rememberStarted()
    val progress by animateFloatAsState(
        targetValue = if (started) 0.72f else 0f,
        animationSpec = tween(1200, easing = FastOutSlowInEasing),
        label = "progress",
    )
    val amount by animateIntAsState(
        targetValue = if (started) 12340 else 0,
        animationSpec = tween(1200, easing = FastOutSlowInEasing),
        label = "amount",
    )

    val columnWidth = when (size) {
        WidgetPreviewSize.SMALL -> 170.dp
        WidgetPreviewSize.MEDIUM -> 220.dp
        WidgetPreviewSize.LARGE -> 260.dp
    }
    val columnHeight = when (size) {
        WidgetPreviewSize.SMALL -> 110.dp
        WidgetPreviewSize.MEDIUM -> 150.dp
        WidgetPreviewSize.LARGE -> 200.dp
    }
    Column(
        modifier = modifier
            .size(width = columnWidth, height = columnHeight)
            .shadow(8.dp, shape)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        colors.primary.copy(alpha = 0.14f),
                        colors.surfaceVariant.copy(alpha = 0.35f),
                    )
                )
            )
            .padding(if (size == WidgetPreviewSize.SMALL) 14.dp else 18.dp),
    ) {
        Text(
            text = stringResource(R.string.rest_budget_for_today),
            color = colors.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
            fontSize = if (size == WidgetPreviewSize.SMALL) 10.sp else 12.sp,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                modifier = Modifier.weight(1f),
                text = remember(amount) { NumberFormat.getIntegerInstance().format(amount) },
                color = colors.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = when (size) {
                    WidgetPreviewSize.SMALL -> 22.sp
                    WidgetPreviewSize.MEDIUM -> 28.sp
                    WidgetPreviewSize.LARGE -> 34.sp
                },
            )
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(R.drawable.ic_add),
                contentDescription = null,
                tint = colors.primary,
            )
        }
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(colors.onSurface.copy(alpha = 0.15f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(colors.primary)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(
                R.string.voice_widget_left_percent,
                (progress * 100).roundToInt(),
            ),
            color = colors.onSurface,
            fontWeight = FontWeight.Medium,
            fontSize = 10.sp,
        )
        if (size == WidgetPreviewSize.LARGE) {
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(
                    R.string.voice_widget_of_daily,
                    remember { NumberFormat.getIntegerInstance().format(1200) },
                ),
                color = colors.onSurfaceVariant,
                fontWeight = FontWeight.Medium,
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
fun VoiceWidgetPreview(
    size: WidgetPreviewSize = WidgetPreviewSize.MEDIUM,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val colors = MaterialTheme.colorScheme
    val started = rememberStarted()
    val percent by animateFloatAsState(
        targetValue = if (started) 0.64f else 0f,
        animationSpec = tween(1000, easing = FastOutSlowInEasing),
        label = "percent",
    )
    val transition = rememberInfiniteTransition(label = "voice")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing)),
        label = "micPulse",
    )
    val bars = ArrayList<Float>(7)
    for (index in 0 until 7) {
        bars.add(
            transition.animateFloat(
                initialValue = 0.3f + (index % 3) * 0.12f,
                targetValue = 0.6f + (index % 4) * 0.1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(750 + index * 110, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "bar$index",
            ).value
        )
    }

    val micSize = if (size == WidgetPreviewSize.SMALL) 36.dp else 44.dp
    Row(
        modifier = modifier
            .size(
                width = when (size) {
                    WidgetPreviewSize.SMALL -> 170.dp
                    WidgetPreviewSize.MEDIUM -> 220.dp
                    WidgetPreviewSize.LARGE -> 240.dp
                },
                height = when (size) {
                    WidgetPreviewSize.SMALL -> 80.dp
                    WidgetPreviewSize.MEDIUM -> 110.dp
                    WidgetPreviewSize.LARGE -> 180.dp
                },
            )
            .shadow(8.dp, shape)
            .clip(shape)
            .background(colors.surfaceVariant.copy(alpha = 0.4f))
            .padding(
                horizontal = if (size == WidgetPreviewSize.SMALL) 10.dp else 14.dp,
                vertical = if (size == WidgetPreviewSize.SMALL) 8.dp else 12.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${(percent * 100).roundToInt()}%",
                color = colors.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = when (size) {
                    WidgetPreviewSize.SMALL -> 18.sp
                    WidgetPreviewSize.MEDIUM -> 24.sp
                    WidgetPreviewSize.LARGE -> 32.sp
                },
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.height(if (size == WidgetPreviewSize.LARGE) 56.dp else 26.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                bars.forEach { height ->
                    Box(
                        modifier = Modifier
                            .width(5.dp)
                            .fillMaxHeight(height)
                            .clip(RoundedCornerShape(3.dp))
                            .background(colors.primary)
                    )
                }
            }
        }
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(micSize + 26.dp * pulse)
                    .border(
                        width = 1.dp,
                        color = colors.primary.copy(alpha = (1f - pulse) * 0.4f),
                        shape = CircleShape,
                    )
            )
            Box(
                modifier = Modifier
                    .size(micSize)
                    .clip(CircleShape)
                    .background(colors.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    modifier = Modifier.size(if (size == WidgetPreviewSize.SMALL) 18.dp else 22.dp),
                    painter = painterResource(R.drawable.ic_mic),
                    contentDescription = null,
                    tint = colors.onPrimary,
                )
            }
        }
    }
}

@Composable
fun CategoryWidgetPreview(
    size: WidgetPreviewSize = WidgetPreviewSize.MEDIUM,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val colors = MaterialTheme.colorScheme
    val started = rememberStarted()
    val pillCount = when (size) {
        WidgetPreviewSize.SMALL -> 2
        WidgetPreviewSize.MEDIUM -> 3
        WidgetPreviewSize.LARGE -> 5
    }
    val fractions = listOf(0.78f, 0.46f, 0.92f, 0.58f, 0.34f).take(pillCount)
    val pillColors =
        listOf(colors.primary, colors.tertiary, colors.error, colors.secondary, colors.primary)
    val pillHeight = when (size) {
        WidgetPreviewSize.SMALL -> 16.dp
        WidgetPreviewSize.MEDIUM -> 22.dp
        WidgetPreviewSize.LARGE -> 24.dp
    }

    Column(
        modifier = modifier
            .size(
                width = if (size == WidgetPreviewSize.SMALL) 160.dp else 210.dp,
                height = when (size) {
                    WidgetPreviewSize.SMALL -> 110.dp
                    WidgetPreviewSize.MEDIUM -> 150.dp
                    WidgetPreviewSize.LARGE -> 220.dp
                },
            )
            .shadow(8.dp, shape)
            .clip(shape)
            .background(colors.surface)
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.categories_title),
                color = colors.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
            )
            Text(
                text = stringResource(R.string.category_widget_budget_percent, 64),
                color = colors.onSurfaceVariant,
                fontWeight = FontWeight.Medium,
                fontSize = 9.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        fractions.forEachIndexed { index, target ->
            val fraction by animateFloatAsState(
                targetValue = if (started) target else 0f,
                animationSpec = tween(900, delayMillis = index * 140, easing = FastOutSlowInEasing),
                label = "pill$index",
            )
            CategoryPillPreview(fraction = fraction, color = pillColors[index], height = pillHeight)
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun CategoryPillPreview(fraction: Float, color: Color, height: Dp = 22.dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2f))
            .background(color.copy(alpha = 0.18f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .clip(RoundedCornerShape(height / 2f))
                .background(color)
        )
    }
}

/**
 * Small live thumbnail of one voice-widget design, used as the trailing content of the
 * design option rows so the choice is visible instead of only named.
 */
@Composable
fun VoiceDesignMini(design: VoiceWidgetDesign, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val started = rememberStarted()
    val progress by animateFloatAsState(
        targetValue = if (started) 0.64f else 0f,
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "voiceDesignMini",
    )

    Box(
        modifier = modifier
            .size(width = 84.dp, height = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceVariant.copy(alpha = 0.4f))
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (design) {
            VoiceWidgetDesign.PERCENT -> Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "${(progress * 100).roundToInt()}%",
                    color = colors.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.onSurface.copy(alpha = 0.2f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.primary)
                    )
                }
            }

            VoiceWidgetDesign.AMOUNT -> Text(
                text = remember { NumberFormat.getIntegerInstance().format(1234) },
                color = colors.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
            )

            VoiceWidgetDesign.RING -> {
                val trackColor = colors.onSurface.copy(alpha = 0.2f)
                val fillColor = colors.primary
                Canvas(modifier = Modifier.size(26.dp)) {
                    val stroke = 3.dp.toPx()
                    drawArc(
                        color = trackColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = stroke),
                    )
                    drawArc(
                        color = fillColor,
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
            }

            VoiceWidgetDesign.GRAPH_BG -> Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                listOf(0.4f, 0.7f, 0.5f, 0.9f, 0.6f).forEach { height ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(height)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.primary)
                    )
                }
            }
        }
    }
}

/**
 * Small live thumbnail of one category-widget design: BATTERY fills the pills, COMPACT
 * keeps them as plain tracks.
 */
@Composable
fun CategoryDesignMini(design: CategoryWidgetDesign, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val started = rememberStarted()
    val first by animateFloatAsState(
        targetValue = if (started) 0.7f else 0f,
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "categoryMiniFirst",
    )
    val second by animateFloatAsState(
        targetValue = if (started) 0.45f else 0f,
        animationSpec = tween(900, delayMillis = 140, easing = FastOutSlowInEasing),
        label = "categoryMiniSecond",
    )
    val filled = design == CategoryWidgetDesign.BATTERY

    Column(
        modifier = modifier
            .size(width = 84.dp, height = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceVariant.copy(alpha = 0.4f))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        CategoryPillPreview(
            fraction = if (filled) first else 0f,
            color = colors.primary,
            height = 10.dp,
        )
        CategoryPillPreview(
            fraction = if (filled) second else 0f,
            color = colors.tertiary,
            height = 10.dp,
        )
    }
}
