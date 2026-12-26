package com.danilkinkin.buckwheat.ui

import com.danilkinkin.buckwheat.ui.PrimaryAction
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.AppLockViewModel

// Full-screen gate shown while the app is locked. Renders instead of the main screen so no
// app content is reachable until the PIN unlocks it.
@Composable
fun AppLockScreen(
    viewModel: AppLockViewModel,
) {
    val pinFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        pinFocusRequester.requestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_lock),
                contentDescription = null,
                modifier = Modifier
                    .size(80.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.extraLarge)
                    .padding(20.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.app_lock_locked_title),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.app_lock_locked_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
            OutlinedTextField(
                value = viewModel.pinInput,
                shape = MaterialTheme.shapes.large,
                onValueChange = viewModel::onPinChange,
                singleLine = true,
                label = { Text(stringResource(R.string.app_lock_pin_label)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { viewModel.verifyPin() }),
                isError = viewModel.unlockError != null,
                enabled = viewModel.lockoutSecondsLeft <= 0 && !viewModel.verifying,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(pinFocusRequester),
            )
            if (viewModel.lockoutSecondsLeft > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(
                        R.string.app_lock_too_many_attempts,
                        viewModel.lockoutSecondsLeft,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (viewModel.unlockError != null && viewModel.lockoutSecondsLeft <= 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = viewModel.unlockError
                        ?: stringResource(R.string.app_lock_pin_wrong),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            // Visible Unlock control: the IME Done action is not available with hardware
            // keyboards or IMEs without an action key, and accessibility input needs a
            // real button.
            Spacer(Modifier.height(16.dp))
            PrimaryAction(
                onClick = { viewModel.verifyPin() },
                enabled = viewModel.pinInput.isNotBlank() &&
                    viewModel.lockoutSecondsLeft <= 0 &&
                    !viewModel.verifying,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (viewModel.verifying) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(stringResource(R.string.app_lock_unlock))
                }
            }
        }
    }
}
