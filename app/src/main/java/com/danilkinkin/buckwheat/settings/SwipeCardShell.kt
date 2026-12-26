package com.danilkinkin.buckwheat.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.ui.featureCardRadius
import com.danilkinkin.buckwheat.ui.motionSpec
import kotlin.math.abs

@Composable
fun swipeAnimatedCardShape(state: SwipeToDismissBoxState): Shape {
    val offset = runCatching { state.requireOffset() }.getOrDefault(0f)
    val dragging by remember(offset) {
        derivedStateOf { abs(offset) > 30 }
    }
    val startCorners by animateDpAsState(
        targetValue = when {
            state.dismissDirection == SwipeToDismissBoxValue.StartToEnd &&
                    dragging -> 8.dp
            else -> featureCardRadius
        },
        animationSpec = motionSpec(spring()),
    )
    val endCorners by animateDpAsState(
        targetValue = when {
            state.dismissDirection == SwipeToDismissBoxValue.EndToStart &&
                    dragging -> 8.dp
            else -> featureCardRadius
        },
        animationSpec = motionSpec(spring()),
    )

    return RoundedCornerShape(
        topStart = startCorners,
        bottomStart = startCorners,
        topEnd = endCorners,
        bottomEnd = endCorners,
    )
}
