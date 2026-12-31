package com.danilkinkin.buckwheat.tools

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.tools.ToolsExtras
import com.danilkinkin.buckwheat.tools.rememberToolsExtras
import com.danilkinkin.buckwheat.ui.LocalReduceMotion
import kotlin.math.abs

/**
 * Small reusable UI kit for Buckwheat's tool screens and cards.
 * - InfoCallout: dismissible explanation card, 44dp+ touch targets
 * - GhostSkeletonRows: neutral loading placeholders that reserve layout
 * - StickyMetricHeader: section header with a trailing live metric
 * - CountUpMoney: reduced-motion / battery-saver aware count-up
 */

@Composable
fun InfoCallout(
    text: String,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.tools_callout_info),
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                painterResource(R.drawable.ic_info), contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(20.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(text, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }
}

@Composable
fun GhostSkeletonRows(
    modifier: Modifier = Modifier,
    rows: Int = 4,
) {
    val base = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    Column(
        modifier = modifier.fillMaxWidth().semantics {
            contentDescription = "Loading"
        },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(rows) { index ->
            Surface(shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(
                    Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(base))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.fillMaxWidth(if (index % 2 == 0) 0.55f else 0.72f)
                            .height(12.dp).clip(RoundedCornerShape(6.dp)).background(base))
                        Box(Modifier.fillMaxWidth(0.35f).height(10.dp)
                            .clip(RoundedCornerShape(5.dp)).background(base.copy(alpha = 0.7f)))
                    }
                    Box(Modifier.size(width = 48.dp, height = 14.dp)
                        .clip(RoundedCornerShape(7.dp)).background(base))
                }
            }
        }
    }
}

@Composable
fun StickyMetricHeader(
    title: String,
    metric: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                title, modifier = Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            )
            Text(
                metric, style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Smoothly counts to [target]; snaps instantaneously when motion is reduced or saver is on. */
@Composable
fun CountUpMoney(
    target: Float,
    format: (Float) -> String,
    modifier: Modifier = Modifier,
) {
    val (extras, _) = rememberToolsExtras()
    val reduceMotion = LocalReduceMotion.current
    val skip = reduceMotion || extras.animationMode == AnimationMode.DISABLED ||
        (extras.batterySaverSkipAnimations && isPowerSaveMode())
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = if (skip) tween(0) else tween(650),
        label = "count-up",
    )
    Text(format(if (skip) target else animated), modifier = modifier,
        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun isPowerSaveMode(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(context) {
        runCatching {
            val power = context.getSystemService(android.os.PowerManager::class.java)
            power?.isPowerSaveMode == true
        }.getOrDefault(false)
    }
}

/**
 * Checks the user's animation preference + reduced motion before callers run decorative motion.
 */
@Composable
fun rememberMotionAllowed(): Boolean {
    val (extras, _) = rememberToolsExtras()
    val reduceMotion = LocalReduceMotion.current
    return !reduceMotion && extras.animationMode != AnimationMode.DISABLED
}

@Composable
fun rememberToolsExtrasForUi(): Pair<ToolsExtras, (ToolsExtras) -> Unit> = rememberToolsExtras()
