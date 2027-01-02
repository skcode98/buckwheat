package com.danilkinkin.buckwheat.base

import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import com.danilkinkin.buckwheat.settings.RevealAmounts
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.SystemBarState
import com.danilkinkin.buckwheat.ui.isNightMode
import com.danilkinkin.buckwheat.util.setSystemStyle
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

data class BottomSheetScrollState(
    val topPadding: Dp,
)

val LocalBottomSheetScrollState = compositionLocalOf { BottomSheetScrollState(0.dp) }

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun BottomSheetWrapper(
    name: String,
    appViewModel: AppViewModel = viewModel(),
    cancelable: Boolean = true,
    requiresAmounts: Boolean = false,
    state: ModalBottomSheetState = rememberModalBottomSheetState(ModalBottomSheetValue.Hidden),
    content: @Composable (state: ModalBottomSheetState) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()

    // Sheets are siblings of one Box, so sibling order decides what is drawn on
    // top and what receives pointer input first. Declare nothing about that order
    // at the call site: the open stack in AppViewModel.sheetStates is the single
    // source of truth (see SheetStack.kt). Later entries sit above earlier ones,
    // and only the last entry may consume system Back.
    val openSheets by appViewModel.sheetStates.collectAsState()
    var lastStackIndex by remember { mutableIntStateOf(0) }
    val stackPosition = sheetStackPosition(openSheets.keys, name, lastStackIndex)
    SideEffect {
        if (name in openSheets) lastStackIndex = stackPosition.depth
    }

    LaunchedEffect(Unit) {
        appViewModel.sheetStates.collect { sheets ->
            val sheet = sheets[name]
            if (sheet != null) {
                state.bindCallback(sheet.callback)
                coroutineScope.launch { state.show(sheet.args) }
            } else if (state.targetValue !== ModalBottomSheetValue.Hidden) {
                coroutineScope.launch { state.hide() }
            }
        }
    }

    DisposableEffect(state.render) {
        if (state.render) coroutineScope.launch { state.realShow() }

        onDispose { }
    }

    var seenFirstValue by remember { mutableStateOf(false) }
    DisposableEffect(state.currentValue) {
        if (seenFirstValue && state.currentValue === ModalBottomSheetValue.Hidden) {
            state.render = false
            appViewModel.closeSheet(name)
        }
        seenFirstValue = true

        onDispose { }
    }

    if (!state.render) return

    val localDensity = LocalDensity.current

    val statusBarHeight = LocalWindowInsets.current.calculateTopPadding()
    val isNightModeNow = isNightMode()

    setSystemStyle(
        style = {
            SystemBarState(
                statusBarColor = Color.Transparent,
                statusBarDarkIcons = !isNightModeNow,
                navigationBarDarkIcons = !isNightModeNow,
                navigationBarColor = Color.Transparent,
            )
        },
        key = state.targetValue,
        confirmChange = { state.targetValue !== ModalBottomSheetValue.Hidden },
    )

    val statusBarFillProgress = if (statusBarHeight == 0.dp) {
        0F
    } else {
        with(localDensity) {
            max(
                statusBarHeight - state.offset.value.roundToInt().toDp(),
                0.toDp(),
            )
        } / statusBarHeight
    }.coerceIn(0f, 1f)
    val dragHandleHeight = if (cancelable) 24.dp else 0.dp
    val contentTopPadding = statusBarHeight * statusBarFillProgress + dragHandleHeight

    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) {
        focusManager.clearFocus()
    }

    var predictiveBackProgress by remember {
        mutableFloatStateOf(0f)
    }

    ModalBottomSheetLayout(
        // Only the topmost sheet paints. A parent sheet stays composed (so its
        // state survives) but is transparent under a child, preventing its header
        // or bottom strip from peeking around the child during navigation.
        modifier = Modifier
            .zIndex(stackPosition.depth.toFloat())
            .alpha(if (stackPosition.isTopmost) 1f else 0f),
        cancelable = cancelable,
        sheetBackgroundColor = MaterialTheme.colorScheme.surface,
        sheetState = state,
        predictiveBackProgress = predictiveBackProgress,
        sheetShape = MaterialTheme.shapes.extraLarge.copy(
            bottomStart = CornerSize(0.dp),
            bottomEnd = CornerSize(0.dp),
            topStart = CornerSize(28.dp * (1F - statusBarFillProgress)),
            topEnd = CornerSize(28.dp * (1F - statusBarFillProgress)),
        ),
        sheetContent = {
            setSystemStyle(
                style = {
                    SystemBarState(
                        statusBarColor = Color.Transparent,
                        statusBarDarkIcons = !isNightModeNow,
                        navigationBarDarkIcons = !isNightModeNow,
                        navigationBarColor = Color.Transparent,
                    )
                },
                key = statusBarFillProgress,
                confirmChange = { statusBarFillProgress > 0.5F },
            )

            Box {
                CompositionLocalProvider(
                    LocalBottomSheetScrollState provides BottomSheetScrollState(
                        topPadding = contentTopPadding,
                    )
                ) {
                    if (requiresAmounts && NumberDisplayConfig.maskAmounts) {
                        Box(Modifier.fillMaxWidth().padding(top = contentTopPadding, bottom = 32.dp),
                            contentAlignment = Alignment.Center) {
                            RevealAmounts()
                        }
                    } else {
                        content(state)
                    }
                }
                if (cancelable) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = statusBarHeight * statusBarFillProgress)
                            .height(dragHandleHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .height(4.dp)
                                .width(40.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                        alpha = 0.4f,
                                    ),
                                    shape = CircleShape,
                                )
                        )
                    }
                }
            }
        }
    ) {}

    PredictiveBackHandler(state.isVisible && stackPosition.isTopmost) { progress ->
        try {
            progress.collect { backEvent ->
                predictiveBackProgress = backEvent.progress
            }

            // Hide first: the wrapper stays in the stack (and keeps its depth)
            // until the exit animation ends, then removes itself when hidden.
            coroutineScope.launch {
                state.hide()
            }
        } catch (e: CancellationException) {
            predictiveBackProgress = 0f
        }
    }
}
