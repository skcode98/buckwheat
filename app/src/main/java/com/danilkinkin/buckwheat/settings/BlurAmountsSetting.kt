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

/**
 * Privacy row: masks money amounts in passive recent-transaction lists (history, home
 * recents). The editor, confirmation sheets and amount entry keep exact values.
 */
@Composable
fun BlurAmountsSetting() {
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()
    val enabled by remember { repository.isBlurRecentsAmountsEnabled() }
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
}

@Preview
@Composable
private fun Preview() {
    BuckwheatTheme {
        BlurAmountsSetting()
    }
}
