package com.danilkinkin.buckwheat.home

import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.animation.core.EaseInOutQuad
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.SwipeableDefaults
import androidx.compose.material.rememberSwipeableState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.LocalWindowSize
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.analytics.ANALYTICS_SHEET
import com.danilkinkin.buckwheat.base.SwipeableSnackbarHost
import com.danilkinkin.buckwheat.base.TopSheetLayout
import com.danilkinkin.buckwheat.notifications.NotificationDetailHost
import com.danilkinkin.buckwheat.base.TopSheetValue
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.SystemBarState
import com.danilkinkin.buckwheat.editor.Editor
import com.danilkinkin.buckwheat.history.History
import com.danilkinkin.buckwheat.keyboard.Keyboard
import com.danilkinkin.buckwheat.onboarding.ON_BOARDING_SHEET
import com.danilkinkin.buckwheat.recalcBudget.RECALCULATE_DAILY_BUDGET_SHEET
import com.danilkinkin.buckwheat.settings.RECURRING_CHARGE_CONFIRM_SHEET
import com.danilkinkin.buckwheat.ui.colorBackground
import com.danilkinkin.buckwheat.ui.colorEditor
import com.danilkinkin.buckwheat.ui.colorKeyboard
import com.danilkinkin.buckwheat.ui.colorOnEditor
import com.danilkinkin.buckwheat.ui.isNightMode
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.LocalReduceMotion
import com.danilkinkin.buckwheat.ui.motionDuration
import com.danilkinkin.buckwheat.ui.saveAppearance
import com.danilkinkin.buckwheat.util.setSystemStyle
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun MainScreen(
    activityResultRegistryOwner: ActivityResultRegistryOwner?,
    spendsViewModel: SpendsViewModel = viewModel(),
    appViewModel: AppViewModel = viewModel(),
) {
    val reduceMotion = LocalReduceMotion.current
    val topSheetState = rememberSwipeableState(
        TopSheetValue.HalfExpanded,
        animationSpec = if (reduceMotion) snap() else SwipeableDefaults.AnimationSpec,
    )
    val coroutineScope = rememberCoroutineScope()

    val localDensity = LocalDensity.current
    val windowSizeClass = LocalWindowSize.current
    val windowInsets = LocalWindowInsets.current

    val snackBarMessage = stringResource(R.string.remove_spent)
    val snackBarAction = stringResource(R.string.remove_spent_undo)
    val context = androidx.compose.ui.platform.LocalContext.current

    val nightMode = isNightMode()

    setSystemStyle(
        style = {
            SystemBarState(
                statusBarColor = Color.Transparent,
                statusBarDarkIcons = !nightMode,
                navigationBarDarkIcons = !nightMode,
                navigationBarColor = Color.Transparent,
            )
        },
        key = nightMode,
    )

    LaunchedEffect(Unit) {
        spendsViewModel.lastRemovedTransaction.collect {
            if (it != null) {
                spendsViewModel.lastRemovedTransaction.value = null
                val removedTx = it
                appViewModel.showSnackbar(
                    message = snackBarMessage,
                    actionLabel = snackBarAction,
                    duration = SnackbarDuration.Long,
                ) { snackbarResult ->
                    if (snackbarResult == SnackbarResult.ActionPerformed) {
                        spendsViewModel.undoRemoveSpent(removedTx)
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        spendsViewModel.lastRemovedBatch.collect { batch ->
            if (batch != null) {
                spendsViewModel.lastRemovedBatch.value = null
                val removedBatch = batch
                appViewModel.showSnackbar(
                    message = context.getString(R.string.bulk_removed, removedBatch.entries.size),
                    actionLabel = snackBarAction,
                    duration = SnackbarDuration.Long,
                ) { snackbarResult ->
                    if (snackbarResult == SnackbarResult.ActionPerformed) {
                        spendsViewModel.undoRemoveSpentBulk(removedBatch)
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        spendsViewModel.requireDistributionRestedBudget.collect {
            if (it) appViewModel.openSheet(PathState(RECALCULATE_DAILY_BUDGET_SHEET))
        }
    }

    LaunchedEffect(Unit) {
        spendsViewModel.pendingRecurringCharges.collect { pending ->
            if (pending.isNotEmpty()) appViewModel.openSheet(PathState(RECURRING_CHARGE_CONFIRM_SHEET))
        }
    }

    LaunchedEffect(Unit) {
        spendsViewModel.requireSetBudget.collect {
            if (it) {
                appViewModel.openSheet(PathState(ON_BOARDING_SHEET))
            } else {
                appViewModel.closeSheet(ON_BOARDING_SHEET)
            }
        }
    }

    LaunchedEffect(Unit) {
        spendsViewModel.periodFinished.collect {
            if (it) appViewModel.openSheet(PathState(ANALYTICS_SHEET))
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colorBackground),
    ) {
        val contentHeight = constraints.maxHeight.toFloat()
        val contentWidth = constraints.maxWidth.toFloat()

        val keyboardAdditionalOffset = windowInsets
            .calculateBottomPadding()
            .minus(16.dp)
            .coerceAtLeast(0.dp)

        val navigationBarOffset = windowInsets
            .calculateBottomPadding()
            .coerceAtLeast(16.dp)

        val systemKeyboardHeight = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        val minKeyboardHeight = with(localDensity) { 260.dp.toPx() }
        val maxKeyboardHeight = maxOf(minKeyboardHeight, contentHeight * 0.68f)
        // Presets scale with screen height so Compact/Normal/Tall keep their
        // proportions on short and tall phones instead of fixed dp heights that
        // squash keys on one and overflow the editor on the other.
        val compactKeyboardHeight =
            (contentHeight * 0.42f).coerceIn(minKeyboardHeight, maxKeyboardHeight)
        val normalKeyboardHeight =
            (contentHeight * 0.52f).coerceIn(minKeyboardHeight, maxKeyboardHeight)
        val tallKeyboardHeight =
            (contentHeight * 0.62f).coerceIn(minKeyboardHeight, maxKeyboardHeight)
        val internalKeyboardHeight = if (windowSizeClass == WindowWidthSizeClass.Compact) {
            normalKeyboardHeight
        } else {
            (contentWidth / 2f).coerceIn(minKeyboardHeight, maxKeyboardHeight)
        }
        val appearance = LocalAppearance.current
        val heightLocked = appearance.keyboardHeightLocked
        var keyboardHeightOverride by remember(appearance.keyboardHeightFraction) {
            mutableFloatStateOf(
                if (appearance.keyboardHeightFraction > 0f) {
                    appearance.keyboardHeightFraction * contentHeight
                } else {
                    0f
                }
            )
        }
        fun persistKeyboardHeight() {
            if (heightLocked || keyboardHeightOverride == 0f) return
            val fraction = keyboardHeightOverride.coerceIn(minKeyboardHeight, maxKeyboardHeight) /
                contentHeight
            coroutineScope.launch {
                saveAppearance(context, appearance.copy(keyboardHeightFraction = fraction))
            }
        }
        val adjustableKeyboardHeight = if (keyboardHeightOverride == 0f) {
            internalKeyboardHeight
        } else {
            keyboardHeightOverride.coerceIn(minKeyboardHeight, maxKeyboardHeight)
        }
        var isDraggingKeyboard by remember { mutableStateOf(false) }
        val currentKeyboardHeightDp = with(localDensity) { adjustableKeyboardHeight.toDp() }

        val isShowSystemKeyboard =
            systemKeyboardHeight != 0.dp && appViewModel.showSystemKeyboard.value
        val isRequestedShowSystemKeyboard =
            systemKeyboardHeight != 0.dp || appViewModel.showSystemKeyboard.value

        val currentKeyboardHeight = if (isShowSystemKeyboard) {
            with(localDensity) { systemKeyboardHeight.toPx() }
        } else {
            adjustableKeyboardHeight
        }

        val editorHeight by remember(
            contentHeight,
            currentKeyboardHeight,
            isShowSystemKeyboard,
            keyboardAdditionalOffset,
            navigationBarOffset
        ) {
            derivedStateOf {
                contentHeight
                    .minus(
                        currentKeyboardHeight
                            .plus(with(localDensity) {
                                if (isShowSystemKeyboard) {
                                    16.dp.toPx()
                                } else {
                                    keyboardAdditionalOffset.toPx()
                                }
                            })
                            .coerceAtLeast(0f)
                    )
                    .coerceAtMost(contentHeight - with(localDensity) { navigationBarOffset.toPx() + 96.dp.toPx() })
            }
        }

        val editorHeightAnimated by animateFloatAsState(
            label = "editorHeightAnimatedValue",
            targetValue = editorHeight,
            animationSpec = tween(durationMillis = motionDuration(reduceMotion, 350)),
        )

        Row {
            if (windowSizeClass != WindowWidthSizeClass.Compact) {
                Surface(
                    color = colorEditor,
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                        .navigationBarsPadding(),
                ) {
                    Box {
                        History()
                        StatusBarStub()
                        SnackbarHost()
                    }
                }
                Spacer(
                    Modifier
                        .fillMaxHeight()
                        .width(16.dp)
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .weight(1f)
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = !isShowSystemKeyboard,
                    enter = fadeIn(
                        tween(
                            durationMillis = motionDuration(reduceMotion, 150),
                            easing = EaseInOutQuad,
                        )
                    ) + slideInVertically(
                        tween(
                            durationMillis = motionDuration(reduceMotion, 150),
                            easing = EaseInOutQuad,
                        )
                    ) { with(localDensity) { 10.dp.toPx().toInt() } },
                    exit = fadeOut(
                        tween(
                            durationMillis = motionDuration(reduceMotion, 150),
                            easing = EaseInOutQuad,
                        )
                    ) + slideOutVertically(
                        tween(
                            durationMillis = motionDuration(reduceMotion, 150),
                            easing = EaseInOutQuad,
                        )
                    ) { with(localDensity) { 10.dp.toPx().toInt() } },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = keyboardAdditionalOffset),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                                .background(colorKeyboard, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(32.dp)
                                    .pointerInput(contentHeight, internalKeyboardHeight, heightLocked) {
                                        if (!heightLocked) {
                                            detectVerticalDragGestures(
                                                onDragStart = { isDraggingKeyboard = true },
                                                onDragEnd = {
                                                    isDraggingKeyboard = false
                                                    persistKeyboardHeight()
                                                },
                                                onDragCancel = {
                                                    isDraggingKeyboard = false
                                                    persistKeyboardHeight()
                                                },
                                            ) { change, dragAmount ->
                                                change.consume()
                                                keyboardHeightOverride =
                                                    ((keyboardHeightOverride.takeIf { it != 0f }
                                                        ?: internalKeyboardHeight) - dragAmount)
                                                        .coerceIn(minKeyboardHeight, maxKeyboardHeight)
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (!isDraggingKeyboard) {
                                    Box(
                                        Modifier
                                            .width(40.dp)
                                            .height(4.dp)
                                            .background(
                                                colorOnEditor.copy(alpha = if (heightLocked) 0.25f else 0.55f),
                                                RoundedCornerShape(50),
                                            ),
                                    )
                                }
                                if (isDraggingKeyboard) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        shape = RoundedCornerShape(percent = 50),
                                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 2.dp),
                                    ) {
                                        Text(
                                            text = "${currentKeyboardHeightDp.value.toInt()}dp",
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                                Surface(
                                    onClick = {
                                        if (!heightLocked) {
                                            keyboardHeightOverride = when {
                                                adjustableKeyboardHeight <
                                                    (compactKeyboardHeight + normalKeyboardHeight) / 2f ->
                                                    normalKeyboardHeight
                                                adjustableKeyboardHeight <
                                                    (normalKeyboardHeight + tallKeyboardHeight) / 2f ->
                                                    tallKeyboardHeight
                                                else -> compactKeyboardHeight
                                            }
                                            persistKeyboardHeight()
                                        }
                                    },
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    shape = RoundedCornerShape(percent = 50),
                                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 14.dp),
                                ) {
                                    Text(
                                        text = stringResource(
                                            when {
                                                adjustableKeyboardHeight <
                                                    (compactKeyboardHeight + normalKeyboardHeight) / 2f ->
                                                    R.string.appearance_compact
                                                adjustableKeyboardHeight <
                                                    (normalKeyboardHeight + tallKeyboardHeight) / 2f ->
                                                    R.string.keyboard_height_normal
                                                else -> R.string.appearance_tall
                                            }
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            Keyboard(
                                modifier = Modifier
                                    .height(with(localDensity) { adjustableKeyboardHeight.toDp() } - 32.dp)
                                    .fillMaxWidth()
                            )
                        }
                    }
                }

                if (windowSizeClass == WindowWidthSizeClass.Compact) {
                    val currentEditorHeight = with(localDensity) {
                        if (isRequestedShowSystemKeyboard) {
                            val halfExpandedOffset = (
                                    -contentHeight +
                                            navigationBarOffset.toPx() +
                                            16.dp.toPx() +
                                            editorHeightAnimated
                                    ).coerceAtMost(0f)

                            (topSheetState.offset.value.coerceIn(
                                halfExpandedOffset,
                                0f
                            ) + contentHeight - navigationBarOffset.toPx() - 16.dp.toPx()).toDp()
                        } else {
                            editorHeightAnimated.toDp()
                        }
                    }

                    TopSheetLayout(
                        swipeableState = topSheetState,
                        customHalfHeight = editorHeightAnimated,
                        lockSwipeable = appViewModel.lockSwipeable,
                        lockDraggable = appViewModel.lockDraggable,
                        sheetContentHalfExpand = {
                            Editor(
                                modifier = Modifier.requiredHeight(currentEditorHeight),
                                onOpenHistory = {
                                    coroutineScope.launch {
                                        topSheetState.animateTo(TopSheetValue.Expanded)
                                    }
                                },
                            )
                        }
                    ) {
                        History(
                            onClose = {
                                coroutineScope.launch {
                                    topSheetState.animateTo(TopSheetValue.HalfExpanded)
                                }
                            }
                        )
                    }

                    StatusBarStub()
                } else {
                    Card(
                        shape = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = colorKeyboard,
                            contentColor = colorOnEditor,
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Editor(
                            modifier = Modifier.requiredHeight(with(localDensity) { editorHeightAnimated.toDp() }),
                        )
                    }
                }
            }
        }

        BottomSheets(activityResultRegistryOwner)
        NotificationDetailHost(appViewModel)

        if (windowSizeClass == WindowWidthSizeClass.Compact) {
            SnackbarHost()
        }
    }
}

@Composable
fun BoxScope.SnackbarHost(
    appViewModel: AppViewModel = viewModel(),
) {
    Column(
        horizontalAlignment = Alignment.End,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            // Above the bottom sheet stack (sheets use their stack depth as zIndex).
            .zIndex(Float.MAX_VALUE)
            .navigationBarsPadding(),
    ) {
        SwipeableSnackbarHost(hostState = remember { appViewModel.snackbarHostState })
    }
}

@Composable
fun StatusBarStub() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .requiredHeight(
                LocalWindowInsets.current.calculateTopPadding()
            )
            .background(colorEditor.copy(alpha = 0.9F))
    )
}
