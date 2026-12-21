package com.danilkinkin.buckwheat.data

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.base.balloon.BalloonController
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.di.TUTORS
import com.danilkinkin.buckwheat.di.TUTORIAL_STAGE
import com.danilkinkin.buckwheat.effects.ConfettiController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

data class SystemBarState (
    val statusBarColor: Color,
    val statusBarDarkIcons: Boolean,
    val navigationBarDarkIcons: Boolean,
    val navigationBarColor: Color,
)

data class PathState (
    val name: String,
    val args: Map<String, Any?> = emptyMap(),
    val callback: (result: Map<String, Any?>) -> Unit = {},
)

// Re-opening an already open sheet moves it to the end of the stack. Sheets are
// drawn and handle Back by stack position, so a sheet must never stay buried
// under one that was opened from it (e.g. Chat -> Local AI -> Chat).
internal fun Map<String, PathState>.withSheetOnTop(state: PathState): Map<String, PathState> =
    (this - state.name) + (state.name to state)

@HiltViewModel
class AppViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    val snackbarHostState = SnackbarHostState()

    // Serializes snackbars: a new message waits instead of dismissing the current
    // one, so an Undo action can never be silently destroyed by a later info toast.
    private val snackbarMutex = Mutex()

    fun showSnackbar(
        message: String,
        actionLabel: String? = null,
        duration: SnackbarDuration =
            if (actionLabel == null) SnackbarDuration.Short else SnackbarDuration.Indefinite,
        snackbarResult: (SnackbarResult) -> Unit = {},
    ) {
        viewModelScope.launch {
            snackbarMutex.withLock {
                snackbarHostState.currentSnackbarData?.dismiss()

                val result = snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = actionLabel,
                    duration = duration,
                )

                snackbarResult(result)
            }
        }
    }

    var confettiController = ConfettiController()
        private set


    var balloonController = BalloonController()
        private set

    var topSheetDown: MutableState<Boolean> = mutableStateOf(false)

    var lockSwipeable: MutableState<Boolean> = mutableStateOf(false)

    var lockDraggable: MutableState<Boolean> = mutableStateOf(false)

    var showSystemKeyboard: MutableState<Boolean> = mutableStateOf(false)

    var statusBarStack: MutableList<() -> SystemBarState> = emptyList<() -> SystemBarState>().toMutableList()

    var sheetStates: MutableStateFlow<Map<String, PathState>> = MutableStateFlow(emptyMap())

    val isDebug: StateFlow<Boolean> = settingsRepository.isDebug()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val showSpentCardByDefault: StateFlow<Boolean> = settingsRepository.isShowSpentCardByDefault()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val tutorialStages = mutableMapOf<TUTORS, StateFlow<TUTORIAL_STAGE>>()

    fun getTutorialStage(name: TUTORS): StateFlow<TUTORIAL_STAGE> =
        tutorialStages.getOrPut(name) {
            settingsRepository.getTutorialStage(name)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TUTORIAL_STAGE.NONE)
        }

    fun setShowSpentCardByDefault(showByDefault: Boolean) {
        viewModelScope.launch {
            settingsRepository.switchShowSpentCardByDefault(showByDefault)
        }
    }

    fun setIsDebug(debug: Boolean) {
        viewModelScope.launch {
            settingsRepository.switchDebug(debug)
        }
    }

    fun openSheet(state: PathState) {
        sheetStates.value = sheetStates.value.withSheetOnTop(state)
    }

    fun closeSheet(name: String) {
        sheetStates.value = sheetStates.value.minus(name)
    }

    fun passTutorial(name: TUTORS) {
        viewModelScope.launch {
            settingsRepository.passTutorial(name)
        }
    }

    fun activateTutorial(name: TUTORS) {
        viewModelScope.launch {
            settingsRepository.activateTutorial(name)
        }
    }
}