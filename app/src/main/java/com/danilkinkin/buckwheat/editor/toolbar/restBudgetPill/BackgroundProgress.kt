package com.danilkinkin.buckwheat.editor.toolbar.restBudgetPill

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FloatTweenSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.base.WavyShape
import com.danilkinkin.buckwheat.ui.LocalReduceMotion
import com.danilkinkin.buckwheat.ui.motionSpec
import com.danilkinkin.buckwheat.util.HarmonizedColorPalette
import com.danilkinkin.buckwheat.util.clamp
import kotlinx.coroutines.launch
import kotlin.math.ceil


@Composable
fun BackgroundProgress(
    harmonizedColor: HarmonizedColorPalette,
    modifier: Modifier = Modifier,
    restBudgetPillViewModel: RestBudgetPillViewModel = hiltViewModel(),
) {
    val percentWithNewSpent by restBudgetPillViewModel.percentWithNewSpent.collectAsStateWithLifecycle()
    val percentWithoutNewSpent by restBudgetPillViewModel.percentWithoutNewSpent.collectAsStateWithLifecycle()

    // fillMaxWidth fractions must stay in 0f..1f; overspend makes the raw percent
    // negative (and a negative spend total can push it above 1).
    val percentWithoutNewSpentAnimated by animateFloatAsState(
        label = "percentRealAnim",
        targetValue = percentWithoutNewSpent.coerceIn(0f, 1f),
        animationSpec = motionSpec(TweenSpec(250)),
    )
    val percentWithNewSpentAnimated = animateFloatAsState(
        label = "percentWithNewSpentAnimated",
        targetValue = percentWithNewSpent.coerceIn(0f, 1f),
        animationSpec = motionSpec(TweenSpec(300)),
    ).value

    val shift = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current

    LaunchedEffect(Unit) {
        if (reduceMotion) return@LaunchedEffect
        fun anim() {
            coroutineScope.launch {
                shift.animateTo(
                    1f,
                    animationSpec = FloatTweenSpec(4000, 0, LinearEasing)
                )
                shift.snapTo(0f)
                anim()
            }
        }

        anim()
    }

    Box(modifier) {
        AnimatedVisibility(
            visible = percentWithNewSpent != percentWithoutNewSpent,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .drawBehind {
                        drawPath(
                            path = Path().apply {
                                val halfPeriod = 30.dp.toPx() / 2
                                val amplitude = (percentWithNewSpentAnimated.clamp(0.96f, 1f) * 2.dp).toPx()

                                moveTo(
                                    size.width - amplitude,
                                    -halfPeriod * 2.5f + halfPeriod * 2 * shift.value
                                )
                                repeat(ceil(size.height / halfPeriod + 3).toInt()) { i ->
                                    relativeQuadraticBezierTo(
                                        dx1 = 2 * amplitude * (if (i % 2 == 0) 1 else -1),
                                        dy1 = halfPeriod / 2,
                                        dx2 = 0f,
                                        dy2 = halfPeriod,
                                    )
                                }
                            },
                            color = harmonizedColor.main.copy(alpha = 0.3f),
                            style = Stroke(
                                width = 2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(
                                        15f,
                                        15f
                                    )
                                )
                            )
                        )
                    }
                    .fillMaxHeight()
                    .fillMaxWidth(percentWithoutNewSpentAnimated),
            )
        }
    }
    Box(modifier) {
        Box(
            modifier = Modifier
                .background(
                    harmonizedColor.main.copy(alpha = 0.15f),
                    shape = WavyShape(
                        period = 30.dp,
                        amplitude = percentWithNewSpentAnimated.clamp(0.96f, 1f) * 2.dp,
                        shift = shift.value,
                    ),
                )
                .fillMaxHeight()
                .fillMaxWidth(percentWithNewSpentAnimated),
        )
    }
}


