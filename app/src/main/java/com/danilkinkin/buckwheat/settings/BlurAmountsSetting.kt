package com.danilkinkin.buckwheat.settings

import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import kotlinx.coroutines.launch

@Composable
internal fun RevealAmounts() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    androidx.compose.material3.TextButton(onClick = {
        scope.launch { SettingsRepository(context).switchBlurRecentsAmounts(false) }
    }) {
        androidx.compose.material3.Text(stringResource(R.string.privacy_reveal))
    }
}

@Composable
fun BlurAmountsSetting() {
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()
    val enabled by remember { repository.isBlurRecentsAmountsEnabled() }
        .collectAsStateWithLifecycle(initialValue = false)
    val privateModeAtLaunch by remember { repository.isPrivateModeAtLaunchEnabled() }
        .collectAsStateWithLifecycle(initialValue = false)

    ButtonRow(
        icon = painterResource(R.drawable.ic_money),
        text = stringResource(R.string.blur_amounts_title),
        description = stringResource(R.string.blur_amounts_description),
        onClick = { scope.launch { repository.switchBlurRecentsAmounts(!enabled) } },
        endContent = {
            Switch(
                checked = enabled,
                onCheckedChange = { value ->
                    scope.launch { repository.switchBlurRecentsAmounts(value) }
                },
            )
        },
    )
    ButtonRow(
        icon = painterResource(R.drawable.ic_lock),
        text = stringResource(R.string.private_mode_at_launch_title),
        description = stringResource(R.string.private_mode_at_launch_description),
        onClick = { scope.launch { repository.switchPrivateModeAtLaunch(!privateModeAtLaunch) } },
        endContent = {
            Switch(
                checked = privateModeAtLaunch,
                onCheckedChange = { value ->
                    scope.launch { repository.switchPrivateModeAtLaunch(value) }
                },
            )
        },
    )
}

@Preview
@Composable
private fun Preview() {
    BuckwheatTheme {
        BlurAmountsSetting()
    }
}
