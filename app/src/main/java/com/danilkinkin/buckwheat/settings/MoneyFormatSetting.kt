package com.danilkinkin.buckwheat.settings

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.util.CurrencySymbolPosition
import com.danilkinkin.buckwheat.util.MoneyAmountStyle
import com.danilkinkin.buckwheat.util.MoneyDecimals
import com.danilkinkin.buckwheat.util.MoneyFormatConfig
import com.danilkinkin.buckwheat.util.MoneyGrouping
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import com.danilkinkin.buckwheat.util.defaultCurrencySymbolPosition
import com.danilkinkin.buckwheat.util.defaultMoneyGrouping
import kotlinx.coroutines.launch
import java.util.Locale

const val MONEY_FORMAT_SHEET = "moneyFormat"

@Composable
fun MoneyFormatSheet() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { SettingsRepository(context) }
    val config by remember { repository.getMoneyFormat() }
        .collectAsStateWithLifecycle(initialValue = NumberDisplayConfig.moneyFormat)
    val locale = Locale.getDefault()
    val roundValues = NumberDisplayConfig.roundValues

    fun save(next: MoneyFormatConfig) {
        scope.launch { repository.setMoneyFormat(next) }
    }

    val localeGrouping = defaultMoneyGrouping(locale)
    val localeSymbolPosition = defaultCurrencySymbolPosition(locale)
    // Effective values: unset keys follow the locale or the legacy Round values toggle.
    val legacyDecimals = if (roundValues) MoneyDecimals.HIDDEN else MoneyDecimals.SHOWN
    val decimals = config.decimals ?: legacyDecimals
    val grouping = config.grouping ?: localeGrouping
    val symbolPosition = config.symbolPosition ?: localeSymbolPosition

    Surface(Modifier.padding(top = LocalBottomSheetScrollState.current.topPadding)) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(bottom = LocalWindowInsets.current.calculateBottomPadding()),
        ) {
            SheetHeading(stringResource(R.string.money_format_title))
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                MoneyFormatSection(R.string.money_format_amount_style) {
                    MoneyOptionCard {
                        MoneyChoiceRow {
                            MoneyChoiceTile(
                                selected = config.style == MoneyAmountStyle.FULL,
                                label = R.string.money_format_amount_style_full,
                                onClick = { save(config.copy(style = MoneyAmountStyle.FULL)) },
                                modifier = Modifier.weight(1f),
                            )
                            MoneyChoiceTile(
                                selected = config.style == MoneyAmountStyle.COMPACT,
                                label = R.string.money_format_amount_style_compact,
                                onClick = { save(config.copy(style = MoneyAmountStyle.COMPACT)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                MoneyFormatSection(R.string.money_format_decimals) {
                    MoneyOptionCard {
                        MoneyChoiceRow {
                            MoneyChoiceTile(
                                selected = decimals == MoneyDecimals.SHOWN,
                                label = R.string.money_format_decimals_shown,
                                onClick = {
                                    save(config.copy(decimals = MoneyDecimals.SHOWN.takeIf { it != legacyDecimals }))
                                },
                                modifier = Modifier.weight(1f),
                            )
                            MoneyChoiceTile(
                                selected = decimals == MoneyDecimals.HIDDEN,
                                label = R.string.money_format_decimals_hidden,
                                onClick = {
                                    save(config.copy(decimals = MoneyDecimals.HIDDEN.takeIf { it != legacyDecimals }))
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                MoneyFormatSection(R.string.money_format_grouping) {
                    MoneyOptionCard {
                        MoneyChoiceRow {
                            MoneyChoiceTile(
                                selected = grouping == MoneyGrouping.INDIAN,
                                label = R.string.money_format_grouping_indian,
                                onClick = {
                                    save(config.copy(grouping = MoneyGrouping.INDIAN.takeIf { it != localeGrouping }))
                                },
                                modifier = Modifier.weight(1f),
                            )
                            MoneyChoiceTile(
                                selected = grouping == MoneyGrouping.WESTERN,
                                label = R.string.money_format_grouping_western,
                                onClick = {
                                    save(config.copy(grouping = MoneyGrouping.WESTERN.takeIf { it != localeGrouping }))
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                MoneyFormatSection(R.string.money_format_symbol_position) {
                    MoneyOptionCard {
                        MoneyChoiceRow {
                            MoneyChoiceTile(
                                selected = symbolPosition == CurrencySymbolPosition.BEFORE,
                                label = R.string.money_format_symbol_before,
                                onClick = {
                                    save(
                                        config.copy(
                                            symbolPosition = CurrencySymbolPosition.BEFORE
                                                .takeIf { it != localeSymbolPosition },
                                        ),
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            )
                            MoneyChoiceTile(
                                selected = symbolPosition == CurrencySymbolPosition.AFTER,
                                label = R.string.money_format_symbol_after,
                                onClick = {
                                    save(
                                        config.copy(
                                            symbolPosition = CurrencySymbolPosition.AFTER
                                                .takeIf { it != localeSymbolPosition },
                                        ),
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                Text(
                    stringResource(R.string.money_format_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun MoneyFormatSection(title: Int, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.semantics { heading() },
        )
        content()
    }
}

@Composable
private fun MoneyOptionCard(content: @Composable () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(Modifier.padding(6.dp)) { content() }
    }
}

@Composable
private fun MoneyChoiceRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

@Composable
private fun MoneyChoiceTile(
    selected: Boolean,
    onClick: () -> Unit,
    label: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val example = when (label) {
                R.string.money_format_amount_style_full -> R.string.preview_full
                R.string.money_format_amount_style_compact -> R.string.preview_compact
                R.string.money_format_decimals_shown -> R.string.preview_decimals
                R.string.money_format_decimals_hidden -> R.string.preview_rounded
                R.string.money_format_grouping_indian -> R.string.preview_indian
                R.string.money_format_grouping_western -> R.string.preview_western
                R.string.money_format_symbol_before -> R.string.preview_before
                else -> R.string.preview_after
            }
            Text(
                stringResource(example),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
