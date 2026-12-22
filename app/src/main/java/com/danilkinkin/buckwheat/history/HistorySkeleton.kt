package com.danilkinkin.buckwheat.history

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.ui.LocalReduceMotion
import kotlinx.coroutines.delay

private const val SKELETON_WINDOW_MS = 900L

// Pulsing placeholder rows shown only for a short window while the history list
// loads its first data. If data arrives (or the app is genuinely empty) the slot
// disappears - it never replaces the empty state permanently.
@Composable
fun HistorySkeletonSlot(isEmpty: Boolean) {
    var windowOver by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SKELETON_WINDOW_MS)
        windowOver = true
    }
    if (!isEmpty || windowOver) return

    val alpha = if (LocalReduceMotion.current) {
        0.75f
    } else {
        val transition = rememberInfiniteTransition(label = "historySkeleton")
        val animated by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.75f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
            label = "historySkeletonAlpha",
        )
        animated
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .alpha(alpha),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(3) {
            Box(
                Modifier
                    .width(90.dp)
                    .height(14.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(7.dp),
                    ),
            )
            repeat(2) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(12.dp),
                        ),
                )
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
