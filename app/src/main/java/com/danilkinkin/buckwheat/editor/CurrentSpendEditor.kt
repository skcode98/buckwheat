package com.danilkinkin.buckwheat.editor

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.util.*
import java.math.BigDecimal

class FocusController {
    var onFocus: MutableState<(() -> Unit)?> = mutableStateOf(null)
    var onBlur: MutableState<(() -> Unit)?> = mutableStateOf(null)

    fun focus() {
        onFocus.value?.let { it() }
    }

    fun blur() {
        onBlur.value?.let { it() }
    }
}

// The amount is always a single line. Cap its band to one large line so it no
// longer stretches over the whole weighted area of the editor; the cap is a max,
// not a fixed height, so it still shrinks on short screens.
private val AMOUNT_DISPLAY_MAX_HEIGHT = 104.dp

@Composable
fun CurrentSpendEditor(
    modifier: Modifier = Modifier,
    focusController: FocusController = remember { FocusController() },
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    appViewModel: AppViewModel = hiltViewModel(),
    editorViewModel: EditorViewModel = hiltViewModel(),
) {
    val localDensity = LocalDensity.current
    val focusManager = LocalFocusManager.current

    val currency by spendsViewModel.currency.collectAsStateWithLifecycle(ExtendCurrency.none())
    val maxFractionDigits = currency.maxFractionDigits()
    val mode by editorViewModel.mode.collectAsStateWithLifecycle(EditMode.ADD)

    var spentValue by remember { mutableStateOf("0") }
    var stage by remember { mutableStateOf(AnimState.IDLE) }
    var currState by remember { mutableStateOf<AnimState?>(null) }
    var requestFocus by remember { mutableStateOf(false) }
    var hide by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    fun calculateValues() {
        spentValue = editorViewModel.rawSpentValue.value ?: ""
        requestFocus = true
    }

    LaunchedEffect(Unit) {
        appViewModel.sheetStates.collect {
            if (it.isEmpty()) {
                requestFocus = true
                hide = false
            } else {
                hide = editorViewModel.rawSpentValue.value == ""
            }
        }
    }

    LaunchedEffect(Unit) {
        spendsViewModel.dailyBudget.collect {
            calculateValues()
        }
    }

    LaunchedEffect(Unit) {
        spendsViewModel.spentFromDailyBudget.collect {
            calculateValues()
        }
    }

    LaunchedEffect(Unit) {
        editorViewModel.rawSpentValue.collect {
            calculateValues()
        }
    }

    LaunchedEffect(Unit) {
        editorViewModel.stage.collect {
            when (it) {
                EditStage.IDLE -> {
                    if (currState === AnimState.EDITING) {
                        stage = AnimState.RESET
                    }
                    calculateValues()
                }
                EditStage.CREATING_SPENT -> {
                    calculateValues()

                    stage = AnimState.EDITING
                }
                EditStage.EDIT_SPENT -> {
                    calculateValues()

                    stage = AnimState.EDITING
                }
                EditStage.COMMITTING_SPENT -> {
                    stage = AnimState.COMMIT
                }
            }

            currState = stage
        }
    }

    LaunchedEffect(focusController) {
        focusController.onFocus.value = {
            if (currState != AnimState.EDITING) {
                requestFocus = true
                calculateValues()

                editorViewModel.startCreatingSpent()
                editorViewModel.modifyEditingSpent(BigDecimal.ZERO)
            }
        }
        focusController.onBlur.value = {
            focusManager.clearFocus()
        }
    }

    BoxWithConstraints(modifier) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.CenterEnd,
        ) {
            if (!hide) {
                EditableTextWithLabel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = AMOUNT_DISPLAY_MAX_HEIGHT),
                    value = spentValue,
                    onChangeValue = {
                        val fixed = fixedNumberString(it, maxFractionDigits)
                        val converted = tryConvertStringToNumber(fixed, maxFractionDigits)

                        editorViewModel.rawSpentValue.value = fixed
                        editorViewModel.modifyEditingSpent(converted.join().toBigDecimal())

                        if (fixed === "") {
                            if (mode === EditMode.ADD) {
                                editorViewModel.resetEditingSpent()
                            }
                        }
                    },
                    currency = currency,
                    focusRequester = focusRequester,
                    maxFractionDigits = maxFractionDigits,
                )

                DisposableEffect(requestFocus) {
                    focusRequester.requestFocus()
                    requestFocus = false

                    onDispose {}
                }
            }
        }
    }
}
