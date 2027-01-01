package com.danilkinkin.buckwheat.wealth

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.ui.featureCardShape
import java.text.NumberFormat
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Composable
internal fun SavingsRing(rate: Double) {
    val label = NumberFormat.getPercentInstance().apply { maximumFractionDigits = 1 }.format(rate / 100)
    val description = stringResource(R.string.wealth_saving_rate, label)
    val sweep = animateFloatAsState(rate.toFloat().coerceIn(0f, 100f) * 3.6f, label = "Savings")
    val ink = LocalContentColor.current
    Box(Modifier.size(88.dp).clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
            val stroke = Stroke(8.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(ink.copy(alpha = .12f), style = stroke)
            if (sweep.value > 0) drawArc(ink, -90f, sweep.value, false, style = stroke)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (rate <= 100) Text(label, style = MaterialTheme.typography.titleSmall)
            else Icon(painterResource(R.drawable.ic_analytics), null, Modifier.size(20.dp))
            Text(stringResource(R.string.wealth_saved_short), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun WalletArt() {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(84.dp)) {
        val unit = size.height / 84
        val left = center.x - 48 * unit
        fun block(x: Int, y: Int, w: Int, h: Int, color: androidx.compose.ui.graphics.Color) {
            drawRoundRect(color, Offset(left + x * unit, y * unit), Size(w * unit, h * unit), CornerRadius(8 * unit))
        }
        block(0, 14, 91, 56, colors.onSurface)
        block(10, 6, 69, 45, colors.tertiary)
        block(15, 13, 69, 45, colors.tertiaryContainer)
        block(0, 23, 92, 55, colors.primary)
        block(64, 39, 34, 22, colors.primaryContainer)
        drawCircle(colors.onPrimaryContainer, 3 * unit, Offset(left + 74 * unit, 50 * unit))
        for (i in 0..2) block(13 + i * 12, 56 - i * 8, 7, 9 + i * 8, colors.onPrimary)
    }
}

@Composable
internal fun ActionGrid(items: List<Pair<Int, Int>>, select: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    items.chunked(2).forEachIndexed { row, pair ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEachIndexed { column, (title, icon) ->
                val index = row * 2 + column
                Surface(onClick = { select(index) }, modifier = Modifier.weight(1f).fillMaxHeight(),
                    shape = featureCardShape, color = colors.surfaceContainerLow, tonalElevation = 1.dp) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            val accent = when ((row + column) % 3) {
                                0 -> colors.primaryContainer
                                1 -> colors.tertiaryContainer
                                else -> colors.secondaryContainer
                            }
                            Surface(shape = MaterialTheme.shapes.medium, color = accent) {
                                Icon(painterResource(icon), null, Modifier.padding(7.dp).size(22.dp))
                            }
                            Icon(painterResource(R.drawable.ic_arrow_forward), null,
                                Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                        }
                        Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MonthBars(points: List<Pair<YearMonth, Long?>>, line: Boolean = false) {
    val values = points.asReversed().map { it.second }
    val high = maxOf(0L, values.filterNotNull().maxOrNull() ?: return).toDouble()
    val low = minOf(0L, values.filterNotNull().minOrNull() ?: return).toDouble()
    val colors = MaterialTheme.colorScheme
    // Exact signed values are accessible in the month rows below.
    Canvas(Modifier.fillMaxWidth().height(124.dp).padding(vertical = 10.dp)) {
        val step = size.width / values.size
        val scale = size.height / (high - low).coerceAtLeast(1.0)
        val zero = (high * scale).toFloat()
        for (i in 0..4) {
            val y = size.height * i / 4
            drawLine(colors.outlineVariant.copy(alpha = .5f), Offset(0f, y), Offset(size.width, y))
        }
        drawLine(colors.outline, Offset(0f, zero), Offset(size.width, zero))
        var previous: Offset? = null
        values.forEachIndexed { i, amount ->
            val x = step * (i + .5f)
            if (line) {
                val point = amount?.let { Offset(x, zero - (it * scale).toFloat()) }
                if (point != null) {
                    previous?.let { drawLine(colors.primary, it, point, 3.dp.toPx()) }
                    val ink = if (point.y > zero) colors.error else colors.primary
                    if (i == values.lastIndex) {
                        drawCircle(ink.copy(alpha = .16f), 9.dp.toPx(), point)
                        drawCircle(ink, 5.dp.toPx(), point)
                    } else {
                        drawCircle(ink, 4.dp.toPx(), point)
                        drawCircle(colors.surfaceContainer, 1.5.dp.toPx(), point)
                    }
                }
                previous = point
                return@forEachIndexed
            }
            when (amount) {
                null -> Unit
                0L -> drawCircle(colors.primary, 3.dp.toPx(), Offset(x, zero))
                else -> {
                    val y = zero - (amount * scale).toFloat()
                    drawRoundRect(if (amount < 0) colors.error else colors.primary,
                        Offset(x - step * .32f, minOf(y, zero)), Size(step * .64f, kotlin.math.abs(y - zero)),
                        CornerRadius(step * .16f))
                }
            }
        }
    }
    val format = DateTimeFormatter.ofPattern("MMM yy")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(11, 6, 0).forEach { Text(points[it].first.format(format), style = MaterialTheme.typography.labelMedium) }
    }
}
