package com.danilkinkin.buckwheat.editor.toolbar.restBudgetPill

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.BigIconButton
import com.danilkinkin.buckwheat.base.balloon.BalloonScope
import com.danilkinkin.buckwheat.base.balloon.rememberBalloonState
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.di.TUTORIAL_STAGE
import com.danilkinkin.buckwheat.di.TUTORS
import com.danilkinkin.buckwheat.editor.EditorViewModel
import com.danilkinkin.buckwheat.ui.*
import com.danilkinkin.buckwheat.util.*
import com.danilkinkin.buckwheat.wallet.WALLET_SHEET
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RowScope.RestBudgetPill(
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    appViewModel: AppViewModel = hiltViewModel(),
    editorViewModel: EditorViewModel = hiltViewModel(),
    restBudgetPillViewModel: RestBudgetPillViewModel = hiltViewModel(),
) {
    val context = LocalContext.current

    val hideOverspendingWarn by spendsViewModel.hideOverspendingWarn.collectAsStateWithLifecycle(false)
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle(ExtendCurrency.none())
    val budgetState by restBudgetPillViewModel.state.collectAsStateWithLifecycle(DaileBudgetState.NOT_SET)
    val editorIsNotVisible by appViewModel.topSheetDown
    val percentWithNewSpent by restBudgetPillViewModel.percentWithNewSpent.collectAsStateWithLifecycle(1f)
    val tutorial by appViewModel.getTutorialStage(TUTORS.OPEN_WALLET).collectAsStateWithLifecycle(TUTORIAL_STAGE.NONE)

    LaunchedEffect(Unit) {
        spendsViewModel.dailyBudget.collect {
            restBudgetPillViewModel.calculateValues(context, editorViewModel.currentSpent)
        }
    }

    LaunchedEffect(Unit) {
        spendsViewModel.spentFromDailyBudget.collect {
            restBudgetPillViewModel.calculateValues(context, editorViewModel.currentSpent)
        }
    }

    LaunchedEffect(Unit) {
        editorViewModel.stage.collect {
            restBudgetPillViewModel.calculateValues(context, editorViewModel.currentSpent)
        }
    }

    DisposableEffect(currency) {
        restBudgetPillViewModel.calculateValues(context, editorViewModel.currentSpent)

        onDispose { }
    }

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
    val percentWithNewSpentAnimated = animateFloatAsState(
        label = "percentWithNewSpentAnimated",
        targetValue = percentWithNewSpent,
        animationSpec = motionSpec(TweenSpec(300)),
    ).value

    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
    val harmonizedColor = when {
        percentWithNewSpentAnimated <= 0f -> toPalette(scheme.error).copy(
            main = scheme.error, container = scheme.errorContainer, onContainer = scheme.onErrorContainer)
        percentWithNewSpentAnimated < 0.25f -> toPalette(scheme.tertiary).copy(
            main = scheme.tertiary, container = scheme.tertiaryContainer, onContainer = scheme.onTertiaryContainer)
        else -> toPalette(scheme.primary).copy(
            main = scheme.primary, container = scheme.primaryContainer, onContainer = scheme.onPrimaryContainer)
    }

    if (
        (hideOverspendingWarn && budgetState == DaileBudgetState.BUDGET_END)
        || budgetState == DaileBudgetState.NOT_SET
    ) {
        BigIconButton(
            icon = painterResource(R.drawable.ic_balance_wallet),
            contentDescription = stringResource(R.string.wallet_title),
            onClick = { appViewModel.openSheet(PathState(WALLET_SHEET)) },
        )
    } else {
        val balloonState = rememberBalloonState()

        BalloonScope(
            modifier = Modifier.weight(1F),
            balloonState = balloonState,
            content = {
                Text(
                    text = stringResource(R.string.tutorial_open_wallet),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            onClose = {
                appViewModel.passTutorial(TUTORS.OPEN_WALLET)
            }
        ) {
            Card(
                modifier = Modifier
                    .weight(1F)
                    // Min height, not fixed: the amount uses a 36sp line height and
                    // clipped at fontScale >= 1.4.
                    .heightIn(min = 52.dp),
                shape = CircleShape,
                colors = CardDefaults.cardColors(
                    containerColor = harmonizedColor.container,
                    contentColor = harmonizedColor.onContainer,
                ),
                onClick = {
                    balloonState.hide()
                    appViewModel.openSheet(PathState(WALLET_SHEET))
                }
            ) {
                // Wrap the text height (min 52.dp comes from the Card above) instead of
                // filling the incoming max height: fillMaxHeight/fillMaxSize children
                // expanded the pill to the whole editor height once the Card lost its
                // fixed height. The background fills the measured pill via matchParentSize.
                Box(
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    BackgroundProgress(
                        harmonizedColor,
                        modifier = Modifier.matchParentSize(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).drawWithLayer {
                            drawContent()
                            val leftOffset = size.width - 20.dp.toPx()
                            drawRect(
                                topLeft = Offset(leftOffset, 0f),
                                size = Size(
                                    20.dp.toPx(),
                                    size.height,
                                ),
                                blendMode = BlendMode.SrcIn,
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Black,
                                        Color.Black.copy(alpha = 0f),
                                    ),
                                    startX = leftOffset,
                                    endX = leftOffset + 14.dp.toPx()
                                )
                            )
                        },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        // Weighted so the label ellipsizes instead of eating the pill;
                        // the value keeps its intrinsic width on the right.
                        Box(modifier = Modifier.weight(1f)) {
                            StatusLabel(harmonizedColor)
                        }
                        ValueLabel(harmonizedColor)
                    }
                }
            }
        }

        DisposableEffect(budgetState, editorIsNotVisible) {
            if (tutorial === TUTORIAL_STAGE.READY_TO_SHOW && !editorIsNotVisible) {
                coroutineScope.launch {
                    delay(2000)
                    balloonState.show()
                }
            }

            onDispose { }
        }
    }
}

fun ContentDrawScope.drawWithLayer(block: ContentDrawScope.() -> Unit) {
    with(drawContext.canvas.nativeCanvas) {
        val checkPoint = saveLayer(null, null)
        block()
        restoreToCount(checkPoint)
    }
}

fun Modifier.drawWithLayer(block: ContentDrawScope.() -> Unit) = this.then(
    Modifier.drawWithContent {
        drawWithLayer {
            block()
        }
    }
)

@Preview(name = "The budget is almost completely spent")
@Composable
private fun Preview() {
    BuckwheatTheme {
        Row {
            RestBudgetPill()
            BigIconButton(
                icon = painterResource(R.drawable.ic_settings),
                contentDescription = null,
                onClick = { },
            )
        }
    }
}

@Preview(name = "Budget half spent")
@Composable
private fun PreviewHalf() {
    BuckwheatTheme {
        Row {
            RestBudgetPill()
        }
    }
}

@Preview(name = "Almost no budget")
@Composable
private fun PreviewFull() {
    BuckwheatTheme {
        Row {
            RestBudgetPill()
        }
    }
}

@Preview(name = "Overspending budget")
@Composable
private fun PreviewOverspending() {
    BuckwheatTheme {
        Row {
            RestBudgetPill()
        }
    }
}

@Preview(name = "Might mode", uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun PreviewNightMode() {
    BuckwheatTheme {
        Row {
            RestBudgetPill()
        }
    }
}
