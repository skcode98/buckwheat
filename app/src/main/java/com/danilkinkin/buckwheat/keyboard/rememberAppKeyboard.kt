package com.danilkinkin.buckwheat.keyboard

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun rememberAppKeyboard(
    keyboardViewModel: KeyboardViewModel = hiltViewModel(),
    manualDispatcher: ((action: KeyboardAction, value: String?) -> Unit) = { _, _ -> },
): PlatformTextInputInterceptor {
    keyboardViewModel.manualDispatcher = manualDispatcher

    return keyboardViewModel.keyboardService
}

@Composable
fun rememberAppKeyboardDispatcher(
    keyboardViewModel: KeyboardViewModel = hiltViewModel(),
    fallbackDispatcher: ((action: KeyboardAction, value: String?) -> Unit) = { _, _ -> },
): ((action: KeyboardAction, value: String?) -> Unit) {
    return { action, value ->
        if (keyboardViewModel.textFiledIsFocus) {
            keyboardViewModel.executeAction(action = action, value = value)
        } else {
            fallbackDispatcher(action, value)
        }
    }
}
