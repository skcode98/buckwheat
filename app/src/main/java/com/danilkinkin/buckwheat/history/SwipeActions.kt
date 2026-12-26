package com.danilkinkin.buckwheat.history

import android.view.MotionEvent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.LocalReduceMotion
import com.danilkinkin.buckwheat.ui.colorEditor
import com.danilkinkin.buckwheat.ui.motionSpec
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.absoluteValue
import kotlin.math.sqrt
import androidx.compose.ui.unit.min

data class SwipeActionsConfig(
    val threshold: Float,
    val icon: Painter?,
    val iconTint: Color,
    val background: Color,
    val backgroundActive: Color,
    val stayDismissed: Boolean,
    val onDismiss: () -> Unit,
)

val DefaultSwipeActionsConfig = SwipeActionsConfig(
    threshold = 0.4f,
    icon = null,
    iconTint = Color.Transparent,
    background = Color.Transparent,
    backgroundActive = Color.Transparent,
    stayDismissed = false,
    onDismiss = {},
)

@OptIn(
    ExperimentalComposeUiApi::class,
)
@Composable
fun SwipeActions(
    modifier: Modifier = Modifier,
    startActionsConfig: SwipeActionsConfig = DefaultSwipeActionsConfig,
    endActionsConfig: SwipeActionsConfig = DefaultSwipeActionsConfig,
    onTried: () -> Unit = {},
    showTutorial: Boolean = false,
    content: @Composable (SwipeToDismissBoxState) -> Unit,
) = BoxWithConstraints(modifier) {
    val width = constraints.maxWidth.toFloat()

    var willDismissDirection: SwipeToDismissBoxValue? by remember {
        mutableStateOf(null)
    }

    val state = rememberSwipeToDismissBoxState(
        positionalThreshold = { totalDistance -> totalDistance * startActionsConfig.threshold },
        confirmValueChange = {
            onTried()
            if (willDismissDirection == SwipeToDismissBoxValue.StartToEnd
                && it == SwipeToDismissBoxValue.StartToEnd
            ) {
                startActionsConfig.onDismiss()
                startActionsConfig.stayDismissed
            } else if (willDismissDirection == SwipeToDismissBoxValue.EndToStart &&
                it == SwipeToDismissBoxValue.EndToStart
            ) {
                endActionsConfig.onDismiss()
                endActionsConfig.stayDismissed
            } else {
                false
            }
        }
    )

    var showingTutorial by remember {
        mutableStateOf(showTutorial)
    }

    val infiniteTransition = rememberInfiniteTransition(label = "swipeTutorial")
    val tutorialX by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = width * (startActionsConfig.threshold) / 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(500, easing = FastOutSlowInEasing, delayMillis = 1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "swipeTutorialX",
    )
    val tutorialDir by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "swipeTutorialDir",
    )
    val tutorialOffset = if (showingTutorial && !LocalReduceMotion.current) {
        tutorialX * (if (tutorialDir > 0.5f) 1f else -1f)
    } else {
        0f
    }

    LaunchedEffect(key1 = Unit, block = {
        snapshotFlow { runCatching { state.requireOffset() }.getOrDefault(0f) }
            .collect {
                willDismissDirection = when {
                    it > width * startActionsConfig.threshold -> SwipeToDismissBoxValue.StartToEnd
                    it < -width * endActionsConfig.threshold -> SwipeToDismissBoxValue.EndToStart
                    else -> null
                }
            }
    })

    val haptic = LocalHapticFeedback.current
    LaunchedEffect(key1 = willDismissDirection, block = {
        if (willDismissDirection != null) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    })

    val enableStartToEnd = startActionsConfig != DefaultSwipeActionsConfig
    val enableEndToStart = endActionsConfig != DefaultSwipeActionsConfig

    SwipeToDismissBox(
        state = state,
        modifier = Modifier
            .pointerInteropFilter {
                if (it.action == MotionEvent.ACTION_DOWN) {
                    showingTutorial = false
                }
                false
            },
        enableDismissFromStartToEnd = enableStartToEnd,
        enableDismissFromEndToStart = enableEndToStart,
        backgroundContent = {
            AnimatedContent(
                targetState = Pair(state.dismissDirection, willDismissDirection != null),
                transitionSpec = {
                    fadeIn(
                        tween(0),
                        initialAlpha = if (targetState.second) 1f else 0f,
                    ) togetherWith fadeOut(
                        tween(0),
                        targetAlpha = if (targetState.second) .7f else 0f,
                    )
                }
            ) { (direction, willDismiss) ->
                val revealSize = remember { Animatable(if (willDismiss) 0f else 0f) }
                val iconSize = remember { Animatable(if (willDismiss) .8f else 1f) }
                LaunchedEffect(key1 = Unit, block = {
                    if (willDismiss) {
                        revealSize.snapTo(0f)
                        launch {
                            revealSize.animateTo(1f, animationSpec = tween(400))
                        }
                        iconSize.snapTo(.8f)
                        iconSize.animateTo(
                            1.25f,
                            spring(
                                dampingRatio = Spring.DampingRatioHighBouncy,
                            )
                        )
                        iconSize.animateTo(
                            1f,
                            spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                            )
                        )
                    }
                })
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            color = when (direction) {
                                SwipeToDismissBoxValue.StartToEnd -> startActionsConfig.background
                                SwipeToDismissBoxValue.EndToStart -> endActionsConfig.background
                                else -> Color.Transparent
                            },
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(
                                CirclePath(
                                    revealSize.value,
                                    direction == SwipeToDismissBoxValue.StartToEnd
                                )
                            )
                            .background(
                                color = when (direction) {
                                    SwipeToDismissBoxValue.StartToEnd -> startActionsConfig.backgroundActive
                                    SwipeToDismissBoxValue.EndToStart -> endActionsConfig.backgroundActive
                                    else -> Color.Transparent
                                },
                            )
                    )
                    Box(
                        modifier = Modifier
                            .align(
                                when (direction) {
                                    SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                                    else -> Alignment.CenterEnd
                                }
                            )
                            .fillMaxHeight()
                            .aspectRatio(1f)
                            .scale(iconSize.value),
                        contentAlignment = Alignment.Center
                    ) {
                        when (direction) {
                            SwipeToDismissBoxValue.StartToEnd -> {
                                if (startActionsConfig.icon !== null) {
                                    Image(
                                        painter = startActionsConfig.icon,
                                        colorFilter = ColorFilter.tint(if (willDismiss) startActionsConfig.iconTint else startActionsConfig.backgroundActive),
                                        contentDescription = null
                                    )
                                }
                            }
                            SwipeToDismissBoxValue.EndToStart -> {
                                if (endActionsConfig.icon !== null) {
                                    Image(
                                        painter = endActionsConfig.icon,
                                        colorFilter = ColorFilter.tint(if (willDismiss) endActionsConfig.iconTint else endActionsConfig.backgroundActive),
                                        contentDescription = null
                                    )
                                }
                            }
                            else -> {}
                        }
                    }
                }
            }
        }
    ) {
        Box(
            modifier = if (showingTutorial) {
                Modifier.graphicsLayer { translationX = tutorialOffset }
            } else {
                Modifier
            }
        ) {
            content(state)
        }
    }
}


class CirclePath(private val progress: Float, private val start: Boolean) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {

        val origin = Offset(
            x = if (start) size.height / 2 else size.width - size.height / 2,
            y = size.center.y,
        )

        val radius = (sqrt(
            size.height * size.height + size.width * size.width
        ) * 1f) * progress

        return Outline.Generic(
            Path().apply {
                addOval(
                    Rect(
                        center = origin,
                        radius = radius,
                    )
                )
            }
        )
    }
}

@Preview(widthDp = 300)
@Composable
private fun PreviewDefault() {
    BuckwheatTheme {
        SwipeActions(
            startActionsConfig = SwipeActionsConfig(
                threshold = 0.4f,
                background = MaterialTheme.colorScheme.tertiaryContainer,
                backgroundActive = MaterialTheme.colorScheme.tertiary,
                iconTint = MaterialTheme.colorScheme.onTertiary,
                icon = painterResource(R.drawable.ic_edit),
                stayDismissed = false,
                onDismiss = {

                }
            ),
            endActionsConfig = SwipeActionsConfig(
                threshold = 0.4f,
                background = MaterialTheme.colorScheme.errorContainer,
                backgroundActive = MaterialTheme.colorScheme.error,
                iconTint = MaterialTheme.colorScheme.onError,
                icon = painterResource(R.drawable.ic_delete_forever),
                stayDismissed = false,
                onDismiss = {

                }
            ),
        ) { state ->
            val offset = runCatching { state.requireOffset() }.getOrDefault(0f)
            val size = with(LocalDensity.current) {
                java.lang.Float.max(
                    java.lang.Float.min(
                        16.dp.toPx(),
                        abs(offset)
                    ), 0f
                ).toDp()
            }

            val animateCorners by remember(offset) {
                derivedStateOf {
                    offset.absoluteValue > 30
                }
            }
            val startCorners by animateDpAsState(
                targetValue = when {
                    state.dismissDirection == SwipeToDismissBoxValue.StartToEnd &&
                            animateCorners -> 8.dp
                    else -> 0.dp
                },
                animationSpec = motionSpec(spring()),
            )
            val endCorners by animateDpAsState(
                targetValue = when {
                    state.dismissDirection == SwipeToDismissBoxValue.EndToStart &&
                            animateCorners -> 8.dp
                    else -> 0.dp
                },
                animationSpec = motionSpec(spring()),
            )

            Box(
                modifier = Modifier.height(IntrinsicSize.Min)
            ) {
                androidx.compose.material3.Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            vertical = min(
                                size / 4f,
                                4.dp
                            )
                        )
                        .clip(RoundedCornerShape(size)),
                    color = colorEditor,
                    shape = RoundedCornerShape(
                        topStart = startCorners,
                        bottomStart = startCorners,
                        topEnd = endCorners,
                        bottomEnd = endCorners,
                    ),
                ) {
                }
                Box(
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    Text(
                        text = "Swipe to dismiss",
                        modifier = Modifier
                            .padding(24.dp)
                            .fillMaxWidth()
                    )
                }
            }
        }
    }
}
