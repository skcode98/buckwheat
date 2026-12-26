package com.danilkinkin.buckwheat.settings

import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.util.MoneyDecimals
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import com.danilkinkin.buckwheat.util.isMoneyDecimalsHidden
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import kotlinx.coroutines.launch

@Composable
fun RoundValuesSetting() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val repository = remember(context) { SettingsRepository(context) }
    val roundValues = isMoneyDecimalsHidden(NumberDisplayConfig.moneyFormat, NumberDisplayConfig.roundValues)

    fun setRoundValues(value: Boolean) {
        coroutineScope.launch {
            repository.updateMoneyFormat {
                it.copy(decimals = if (value) MoneyDecimals.HIDDEN else MoneyDecimals.SHOWN)
            }
        }
    }

    ButtonRow(
        icon = painterResource(R.drawable.ic_currency),
        text = stringResource(R.string.round_values_title),
        description = stringResource(R.string.round_values_description),
        onClick = { setRoundValues(!roundValues) },
        endContent = {
            Switch(
                checked = roundValues,
                onCheckedChange = { setRoundValues(it) },
            )
        },
    )
}

@Preview
@Composable
private fun Preview() {
    BuckwheatTheme {
        RoundValuesSetting()
    }
}
