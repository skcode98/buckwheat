package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.ui.PrimaryAction
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenu as ExposedDropdownMenuExt
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme as M3Theme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ImeAwareAlertDialog
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.data.AppLockViewModel
import com.danilkinkin.buckwheat.util.APP_LOCK_PIN_MAX_LENGTH
import com.danilkinkin.buckwheat.util.APP_LOCK_PIN_MIN_LENGTH
import com.danilkinkin.buckwheat.util.appLockLockoutMillis
import com.danilkinkin.buckwheat.util.generatePinHash
import com.danilkinkin.buckwheat.util.isLegacyPinHash
import com.danilkinkin.buckwheat.util.verifyPinHash
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class AppLockDialog { SETUP, MENU, CHANGE, REMOVE }

private data class SmartTimeoutOption(val labelRes: Int, val seconds: Int)

private val smartTimeoutOptions = listOf(
    SmartTimeoutOption(R.string.app_lock_smart_timeout_off, 0),
    SmartTimeoutOption(R.string.app_lock_smart_timeout_10s, 10),
    SmartTimeoutOption(R.string.app_lock_smart_timeout_30s, 30),
    SmartTimeoutOption(R.string.app_lock_smart_timeout_1m, 60),
    SmartTimeoutOption(R.string.app_lock_smart_timeout_5m, 300),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppLockSetting(
    viewModel: AppLockViewModel,
) {
    val coroutineScope = rememberCoroutineScope()
    val repository = viewModel.repository
    var hasPin by remember { mutableStateOf(false) }
    var activeDialog by remember { mutableStateOf<AppLockDialog?>(null) }

    var smartTimeoutEnabled by remember { mutableStateOf(true) }
    var smartTimeoutSeconds by remember { mutableIntStateOf(30) }

    LaunchedEffect(Unit) {
        hasPin = repository.getPinHash() != null
        smartTimeoutEnabled = repository.getSmartTimeoutEnabled().first()
        smartTimeoutSeconds = repository.getSmartTimeoutSeconds().first()
    }

    TextRow(
        icon = painterResource(R.drawable.ic_lock),
        text = stringResource(R.string.app_lock_title),
        description = stringResource(R.string.app_lock_description),
        endIcon = painterResource(R.drawable.ic_arrow_right),
        modifier = Modifier.clickable {
            activeDialog = if (hasPin) AppLockDialog.MENU else AppLockDialog.SETUP
        },
    )

    if (hasPin) {
        // Smart timeout config
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_lock_smart_timeout),
                    style = M3Theme.typography.bodyLarge,
                )
                Text(
                    text = stringResource(R.string.app_lock_smart_timeout_desc),
                    style = M3Theme.typography.bodyMedium,
                    color = M3Theme.colorScheme.onSurfaceVariant,
                )
            }
            var expanded by remember { mutableStateOf(false) }
            val selectedLabel = smartTimeoutOptions
                .firstOrNull { it.seconds == smartTimeoutSeconds }
                ?.let { stringResource(it.labelRes) }
                ?: stringResource(R.string.app_lock_smart_timeout_off)

            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = !expanded },
            ) {
                OutlinedTextField(
                    value = selectedLabel,
                    shape = M3Theme.shapes.large,
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        .width(120.dp),
                    textStyle = M3Theme.typography.bodyMedium,
                    singleLine = true,
                )
                ExposedDropdownMenuExt(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                ) {
                    smartTimeoutOptions.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(option.labelRes)) },
                            onClick = {
                                smartTimeoutSeconds = option.seconds
                                expanded = false
                                coroutineScope.launch {
                                    repository.setSmartTimeoutSeconds(option.seconds)
                                    if (option.seconds > 0) {
                                        repository.setSmartTimeoutEnabled(true)
                                        smartTimeoutEnabled = true
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    when (activeDialog) {
        AppLockDialog.SETUP -> PinSetupDialog(
            repository = repository,
            onDone = {
                hasPin = true
                activeDialog = null
                coroutineScope.launch { viewModel.refresh() }
            },
            onCancel = { activeDialog = null },
        )

        AppLockDialog.MENU -> AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text(stringResource(R.string.app_lock_title), style = M3Theme.typography.titleLarge) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TextButton(
                        onClick = { activeDialog = AppLockDialog.CHANGE },
                    ) {
                        Text(stringResource(R.string.app_lock_change_pin))
                    }
                    TextButton(
                        onClick = { activeDialog = AppLockDialog.REMOVE },
                    ) {
                        Text(stringResource(R.string.app_lock_remove_pin))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { activeDialog = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )

        AppLockDialog.CHANGE -> PinChangeDialog(
            repository = repository,
            onDone = {
                activeDialog = null
                coroutineScope.launch { viewModel.refresh() }
            },
            onCancel = { activeDialog = null },
        )

        AppLockDialog.REMOVE -> AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text(stringResource(R.string.app_lock_remove_title), style = M3Theme.typography.titleLarge) },
            text = { Text(stringResource(R.string.app_lock_remove_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        coroutineScope.launch {
                            repository.setPinHash(null)
                            repository.setEnabled(false)
                        }
                        hasPin = false
                        activeDialog = null
                        coroutineScope.launch { viewModel.refresh() }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = M3Theme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.app_lock_remove_pin))
                }
            },
            dismissButton = {
                TextButton(onClick = { activeDialog = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )

        null -> Unit
    }
}

@Composable
private fun PinSetupDialog(
    repository: com.danilkinkin.buckwheat.data.AppLockRepository,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(0) }
    var firstPin by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun onPinChange(value: String) {
        pin = value.filter { it.isDigit() }.take(APP_LOCK_PIN_MAX_LENGTH)
        error = null
    }

    ImeAwareAlertDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = {
            Text(
                stringResource(
                    if (step == 0) R.string.app_lock_setup_title
                    else R.string.app_lock_confirm_title,
                ),
                style = M3Theme.typography.titleLarge,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PinInputField(pin = pin, onPinChange = ::onPinChange)
                error?.let {
                    Text(
                        text = it,
                        style = M3Theme.typography.bodyMedium,
                        color = M3Theme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            PrimaryAction(
                enabled = !busy,
                onClick = {
                    when (step) {
                        0 -> {
                            if (pin.length < APP_LOCK_PIN_MIN_LENGTH ||
                                pin.length > APP_LOCK_PIN_MAX_LENGTH
                            ) {
                                error = context.getString(
                                    R.string.app_lock_pin_invalid,
                                    APP_LOCK_PIN_MIN_LENGTH,
                                    APP_LOCK_PIN_MAX_LENGTH,
                                )
                            } else {
                                firstPin = pin
                                pin = ""
                                step = 1
                                error = null
                            }
                        }

                        else -> {
                            if (pin != firstPin) {
                                error = context.getString(R.string.app_lock_pin_mismatch)
                            } else {
                                busy = true
                                val hash = generatePinHash(pin)
                                coroutineScope.launch {
                                    repository.setPinHash(hash)
                                    repository.setEnabled(true)
                                    onDone()
                                }
                            }
                        }
                    }
                },
            ) {
                Text(stringResource(if (step == 0) R.string.app_lock_next else R.string.app_lock_save))
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onCancel) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun PinChangeDialog(
    repository: com.danilkinkin.buckwheat.data.AppLockRepository,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(0) }
    var newPin by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var storedHash by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        storedHash = repository.getPinHash()
    }

    fun onPinChange(value: String) {
        pin = value.filter { it.isDigit() }.take(APP_LOCK_PIN_MAX_LENGTH)
        error = null
    }

    ImeAwareAlertDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = {
            Text(
                stringResource(
                    when (step) {
                        0 -> R.string.app_lock_pin_current
                        1 -> R.string.app_lock_setup_title
                        else -> R.string.app_lock_confirm_title
                    }
                ),
                style = M3Theme.typography.titleLarge,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PinInputField(pin = pin, onPinChange = ::onPinChange)
                error?.let {
                    Text(
                        text = it,
                        style = M3Theme.typography.bodyMedium,
                        color = M3Theme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            PrimaryAction(
                enabled = !busy,
                onClick = {
                    when (step) {
                        0 -> {
                            val hash = storedHash
                            if (hash == null) {
                                error = context.getString(R.string.app_lock_pin_wrong)
                                return@PrimaryAction
                            }
                            busy = true
                            coroutineScope.launch {
                                try {
                                    val lockoutUntil = repository.getLockoutUntil()
                                    if (lockoutUntil > System.currentTimeMillis()) {
                                        val secs =
                                            ((lockoutUntil - System.currentTimeMillis()) / 1000).toInt()
                                        error = context.getString(R.string.app_lock_too_many_attempts, secs)
                                    } else if (verifyPinHash(pin, hash)) {
                                        if (isLegacyPinHash(hash)) {
                                            val upgraded = generatePinHash(pin)
                                            storedHash = upgraded
                                            repository.setPinHash(upgraded)
                                        }
                                        repository.setFailedAttempts(0)
                                        pin = ""
                                        step = 1
                                        error = null
                                    } else {
                                        val attempts = repository.getFailedAttempts() + 1
                                        repository.setFailedAttempts(attempts)
                                        val lockoutMs = appLockLockoutMillis(attempts)
                                        if (lockoutMs > 0) {
                                            repository.setLockoutUntil(System.currentTimeMillis() + lockoutMs)
                                        }
                                        error = context.getString(R.string.app_lock_pin_wrong)
                                    }
                                } finally {
                                    busy = false
                                }
                            }
                        }

                        1 -> {
                            if (pin.length < APP_LOCK_PIN_MIN_LENGTH ||
                                pin.length > APP_LOCK_PIN_MAX_LENGTH
                            ) {
                                error = context.getString(
                                    R.string.app_lock_pin_invalid,
                                    APP_LOCK_PIN_MIN_LENGTH,
                                    APP_LOCK_PIN_MAX_LENGTH,
                                )
                            } else {
                                newPin = pin
                                pin = ""
                                step = 2
                                error = null
                            }
                        }

                        else -> {
                            if (pin != newPin) {
                                error = context.getString(R.string.app_lock_pin_mismatch)
                            } else {
                                busy = true
                                val nextHash = generatePinHash(pin)
                                coroutineScope.launch {
                                    repository.setPinHash(nextHash)
                                    onDone()
                                }
                            }
                        }
                    }
                },
            ) {
                Text(stringResource(if (step == 2) R.string.app_lock_save else R.string.app_lock_next))
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onCancel) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun PinInputField(
    pin: String,
    onPinChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = pin,
        shape = M3Theme.shapes.large,
        onValueChange = onPinChange,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth(),
    )
}
