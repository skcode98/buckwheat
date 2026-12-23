package com.danilkinkin.buckwheat.ui

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.AppLockViewModel
import com.danilkinkin.buckwheat.util.AppLockBiometricKey
import androidx.biometric.BiometricPrompt.CryptoObject

// Full-screen gate shown while the app is locked. Renders instead of the main screen so no
// app content is reachable until the PIN (or biometrics) unlocks it.
@Composable
fun AppLockScreen(
    viewModel: AppLockViewModel,
) {
    val context = LocalContext.current
    val pinFocusRequester = remember { FocusRequester() }

    val allowedAuthenticators = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        }
    }
    val canUseBiometric = remember(allowedAuthenticators) {
        BiometricManager.from(context).canAuthenticate(allowedAuthenticators) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    val biometricPrompt = remember {
        val activity = context as? FragmentActivity
        activity?.let { host ->
            BiometricPrompt(
                host,
                ContextCompat.getMainExecutor(host),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                        result: BiometricPrompt.AuthenticationResult,
                    ) {
                        val cipher = result.cryptoObject?.cipher
                        val secret = viewModel.biometricSecret
                        if (cipher != null &&
                            secret != null &&
                            AppLockBiometricKey.verifySecret(cipher, secret)
                        ) {
                            viewModel.unlockWithBiometric()
                        } else {
                            viewModel.disableBiometric(keyLost = true)
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        // User-initiated cancellation (tapped "Use PIN" button, swiped away,
                        // or pressed back) should NOT disable biometric — they'll want it next
                        // time. Only fatal errors (key lost, hardware unavailable) disable it.
                        when (errorCode) {
                            BiometricPrompt.ERROR_USER_CANCELED,
                            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                            BiometricPrompt.ERROR_CANCELED,
                            -> { /* user cancelled — do nothing */ }
                            else -> viewModel.disableBiometric()
                        }
                    }

                    override fun onAuthenticationFailed() {
                        // Wrong fingerprint/face — prompt stays open, no action needed.
                    }
                },
            )
        }
    }

    fun buildPromptInfo(): BiometricPrompt.PromptInfo {
        return BiometricPrompt.PromptInfo.Builder()
            .setTitle(context.getString(R.string.app_lock_biometric_prompt_title))
            .setSubtitle(context.getString(R.string.app_lock_biometric_prompt_subtitle))
            .setAllowedAuthenticators(allowedAuthenticators)
            .setNegativeButtonText(context.getString(R.string.app_lock_biometric_prompt_cancel))
            .build()
    }

    fun promptBiometric() {
        val iv = viewModel.biometricIv ?: run {
            viewModel.disableBiometric(keyLost = true)
            return
        }
        val cipher = AppLockBiometricKey.createDecryptCipher(iv)
        if (cipher == null) {
            viewModel.disableBiometric(keyLost = true)
            return
        }
        biometricPrompt?.authenticate(buildPromptInfo(), CryptoObject(cipher))
    }

    LaunchedEffect(Unit) {
        pinFocusRequester.requestFocus()
        if (viewModel.showBiometricButton && canUseBiometric && viewModel.biometricIv != null) {
            promptBiometric()
        }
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
            Button(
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
            if (viewModel.showBiometricButton && canUseBiometric) {
                Spacer(Modifier.height(24.dp))
                Button(onClick = { promptBiometric() }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_fingerprint),
                        contentDescription = null,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.app_lock_biometric_title))
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { viewModel.hideBiometricButton() }) {
                    Text(stringResource(R.string.app_lock_biometric_prompt_cancel))
                }
            }
            if (viewModel.biometricKeyLost) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.app_lock_biometric_key_lost),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
