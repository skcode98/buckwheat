package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.util.CurrencySymbolPosition
import com.danilkinkin.buckwheat.util.MoneyAmountStyle
import com.danilkinkin.buckwheat.util.MoneyDecimals
import com.danilkinkin.buckwheat.util.MoneyFormatConfig
import com.danilkinkin.buckwheat.util.MoneyGrouping
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import com.danilkinkin.buckwheat.util.defaultCurrencySymbolPosition
import com.danilkinkin.buckwheat.util.defaultMoneyGrouping
import com.danilkinkin.buckwheat.util.formatMoneyNumber
import com.danilkinkin.buckwheat.util.isMoneyDecimalsHidden
import com.danilkinkin.buckwheat.util.numberFormat
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.Locale

const val MONEY_FORMAT_SHEET = "moneyFormat"

@Composable
fun MoneyFormatSheet(currency: ExtendCurrency) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember(context) { SettingsRepository(context) }
    val config = NumberDisplayConfig.moneyFormat
    val hidden = isMoneyDecimalsHidden(config, NumberDisplayConfig.roundValues)
    val locale = Locale.getDefault()
    val sampleOnly = currency.type == ExtendCurrency.Type.NONE
    val unit = if (sampleOnly) ExtendCurrency.getInstance("INR") else currency
    val grouping = config.grouping ?: defaultMoneyGrouping(locale)
    val position = config.symbolPosition ?: if (unit.type == ExtendCurrency.Type.CUSTOM) {
        CurrencySymbolPosition.AFTER
    } else defaultCurrencySymbolPosition(locale, unit.value)

    fun save(change: (MoneyFormatConfig) -> MoneyFormatConfig) {
        scope.launch { repository.updateMoneyFormat(change) }
    }

    // Only synthetic examples bypass the amount mask.
    fun sample(value: String, format: MoneyFormatConfig = config) =
        numberFormat(context, BigDecimal(value), unit, mask = false, moneyFormat = format).trim()

    Surface(Modifier.padding(top = LocalBottomSheetScrollState.current.topPadding)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = LocalWindowInsets.current.calculateBottomPadding())) {
            // Keep examples visible while choosing lower options, unless space is tight.
            val pin = maxHeight >= 480.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val scroll = Modifier.verticalScroll(rememberScrollState())
            Column(
                if (pin) Modifier else scroll,
            ) {
                SheetHeading(stringResource(R.string.money_format_title))
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Column(
                        Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(stringResource(R.string.money_example), style = MaterialTheme.typography.labelLarge)
                        Text(
                            sample("1234567.89"),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                        Text(sample("245.75"), style = MaterialTheme.typography.titleMedium)
                        if (sampleOnly) {
                            Text(stringResource(R.string.money_example_currency, unit.value.orEmpty()),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Column(
                    (if (pin) Modifier.weight(1f, fill = false).then(scroll) else Modifier)
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    MoneyChoices(
                        R.string.money_format_amount_style, config.style, MoneyAmountStyle.entries,
                        label = { if (it == MoneyAmountStyle.FULL) R.string.money_format_amount_style_full
                            else R.string.money_format_amount_style_compact },
                        example = { sample("12500", config.copy(style = it)) },
                    ) { choice -> save { it.copy(style = choice) } }
                    DecimalsSwitch(hidden) { shown ->
                        save { it.copy(decimals = if (shown) MoneyDecimals.SHOWN else MoneyDecimals.HIDDEN) }
                    }
                    MoneyChoices(
                        R.string.money_format_grouping, grouping, MoneyGrouping.entries,
                        label = { if (it == MoneyGrouping.INDIAN) R.string.money_format_grouping_indian
                            else R.string.money_format_grouping_western },
                        example = { formatMoneyNumber(BigDecimal("1234567"), it, locale) },
                    ) { choice -> save { it.copy(grouping = choice) } }
                    MoneyChoices(
                        R.string.money_format_symbol_position, position, CurrencySymbolPosition.entries,
                        label = { if (it == CurrencySymbolPosition.BEFORE) R.string.money_format_symbol_before
                            else R.string.money_format_symbol_after },
                        example = { sample("500", config.copy(symbolPosition = it)) },
                    ) { choice -> save { it.copy(symbolPosition = choice) } }
                    Text(stringResource(R.string.money_format_note), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun DecimalsSwitch(hidden: Boolean, onChange: (Boolean) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().toggleable(!hidden, role = Role.Switch, onValueChange = onChange)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.money_show_decimals), style = MaterialTheme.typography.titleMedium)
                val state = if (hidden) R.string.money_rounding_enabled else R.string.money_rounding_disabled
                Text(stringResource(R.string.money_rounding_sync, stringResource(state)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = !hidden, onCheckedChange = null)
        }
    }
}

@Composable
private fun <T> MoneyChoices(
    title: Int,
    selected: T,
    choices: List<T>,
    label: (T) -> Int,
    example: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            choices.forEach { choice ->
                val active = choice == selected
                val colors = MaterialTheme.colorScheme
                Surface(
                    modifier = Modifier.weight(1f).heightIn(min = 64.dp)
                        .selectable(selected = active, role = Role.RadioButton) { onSelect(choice) },
                    shape = MaterialTheme.shapes.large,
                    color = if (active) colors.secondaryContainer else colors.surfaceContainerLow,
                    border = BorderStroke(if (active) 2.dp else 1.dp, if (active) colors.primary else colors.outlineVariant),
                ) {
                    Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(example(choice), style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                        Text(stringResource(label(choice)), style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}
