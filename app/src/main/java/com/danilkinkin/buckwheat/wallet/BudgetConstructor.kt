package com.danilkinkin.buckwheat.wallet

import androidx.compose.animation.*
import androidx.compose.animation.core.EaseInOutQuad
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.budget.BudgetScope
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_CUSTOM
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_DAILY
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_MONTHLY
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_WEEKLY
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_YEARLY
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.data.budget.presetFinishDate
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.tools.FilterableTransaction
import com.danilkinkin.buckwheat.tools.InfoCallout
import com.danilkinkin.buckwheat.tools.ToolsStore
import com.danilkinkin.buckwheat.tools.budgetFilterPreview
import com.danilkinkin.buckwheat.tools.rememberToolsPref
import com.danilkinkin.buckwheat.util.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.time.LocalDate
import java.util.*


@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BudgetConstructor(
    forceChange: Boolean = false,
    appViewModel: AppViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    onChange: (budget: BigDecimal, startDate: Date?, finishDate: Date?, scope: BudgetScope) -> Unit =
        { _, _, _, _ -> },
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val budget by spendsViewModel.budget.collectAsStateWithLifecycle()
    val spent by spendsViewModel.spent.collectAsStateWithLifecycle()
    val spentFromDailyBudget by spendsViewModel.spentFromDailyBudget.collectAsStateWithLifecycle()
    val startPeriodDate by spendsViewModel.startPeriodDate.collectAsStateWithLifecycle()
    val finishPeriodDate by spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()
    val storedScope by spendsViewModel.budgetScope.collectAsStateWithLifecycle()
    val accounts by spendsViewModel.accounts.collectAsStateWithLifecycle()
    val multiAccountEnabled by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
    val periodTransactions by spendsViewModel.periodTransactions.collectAsStateWithLifecycle()
    val (budgetFilters, _) = rememberToolsPref(ToolsStore::budgetFilters, ToolsStore::setBudgetFilters)

    var periodPreset by remember(storedScope.periodType) { mutableStateOf(storedScope.periodType) }
    var selectedAccountIds by remember(storedScope.accountIds) {
        mutableStateOf(parseAccountIds(storedScope.accountIds))
    }
    var showAccountPicker by remember { mutableStateOf(false) }

    fun currentScope(): BudgetScope = storedScope.copy(
        periodType = periodPreset,
        accountIds = selectedAccountIds.sorted().joinToString(","),
    )

    var rawBudget by remember(budget) {
        if (budget.isZero()) {
            return@remember mutableStateOf("")
        }

        // Initialize the amount field from the TOTAL budget so it matches the Total
        // caption and tapping Change budget untouched does not overwrite the total
        // with the remaining/rest amount (data-corruption risk).
        val amount =
            budget
                .setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString()

        val converted = if (amount != "0") {
            tryConvertStringToNumber(amount)
        } else {
            Triple("", "0", "")
        }

        mutableStateOf(converted.first + converted.second)
    }
    var budgetCache by remember(budget) {
        // Mirror rawBudget: amount field holds the TOTAL budget (not rest), matching
        // the Total caption so Change budget preserves the total unless the user edits it.
        val amount =
            budget
                .setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString()

        mutableStateOf(BigDecimal(amount))
    }
    val dateToValue = remember { mutableStateOf(finishPeriodDate) }
    val startDateToValue = remember { mutableStateOf<Date?>(startPeriodDate) }
    val showUseSuggestion by remember {
        derivedStateOf {
            val useBudget = budget != budgetCache && !budget.isZero()

            val currentFinishDate = finishPeriodDate
            val length = if (currentFinishDate !== null) {
                countDays(
                    currentFinishDate,
                    startPeriodDate,
                )
            } else {
                0
            }
            val suggestedFinishDate = LocalDate.now().plusDays(length.toLong() - 1).toDate()

            val useDate = length != 0
                    && (currentFinishDate == null || !isSameDay(
                suggestedFinishDate.time,
                currentFinishDate.time
            ))

            useBudget || useDate
        }
    }

    val keyboardController = LocalSoftwareKeyboardController.current

    val suggestedBudget by spendsViewModel.suggestedBudget.collectAsStateWithLifecycle()
    val filteredPreview = remember(periodTransactions, selectedAccountIds, budgetFilters) {
        val scoped = if (selectedAccountIds.isEmpty()) {
            periodTransactions
        } else {
            periodTransactions.filter { it.accountId in selectedAccountIds }
        }.filterNot { it.isBudgetMarker }
        val filterable = scoped.map { tx ->
            FilterableTransaction(
                amount = tx.value.abs(),
                category = tx.category.orEmpty(),
                isIncome = tx.type == TransactionType.INCOME,
                isTransfer = tx.type == TransactionType.TRANSFER,
                addedToBudget = true,
            )
        }
        budgetFilterPreview(filterable, budgetFilters)
    }

    fun openBudgetDetails(mode: String) {
        appViewModel.openSheet(
            PathState(
                name = BUDGET_SUGGESTION_SHEET,
                args = mapOf(BUDGET_SUGGESTION_MODE to mode),
                callback = { result ->
                    val amount = result["budget"] as? BigDecimal
                    if (amount != null) {
                        rawBudget = tryConvertStringToNumber(amount.toString()).join(third = false)
                        budgetCache = amount

                        val days = result["days"] as? Int
                        if (days != null && days > 0) {
                            dateToValue.value = LocalDate.now().plusDays(days.toLong() - 1).toDate()
                        }

                        onChange(
                            budgetCache,
                            startDateToValue.value,
                            dateToValue.value,
                            currentScope(),
                        )
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                },
            )
        )
    }

    Column {
        val selectedEndDate = dateToValue.value
        val days = if (selectedEndDate != null) countDaysToToday(selectedEndDate) else 0

        Row(
            modifier = Modifier.padding(start = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            UseLastSuggestionChip(
                visible = showUseSuggestion,
                onClick = { openBudgetDetails(BUDGET_SUGGESTION_MODE_PREVIOUS) }
            )

            SuggestedBudgetChip(
                suggested = suggestedBudget,
                onClick = { openBudgetDetails(BUDGET_SUGGESTION_MODE_SUGGESTED) }
            )
        }

        val focusRequester = remember { FocusRequester() }

        BasicTextField(
            value = rawBudget,
            interactionSource = interactionSource,
            onValueChange = {
                if (it.isEmpty()) {
                    rawBudget = ""
                    budgetCache = BigDecimal.ZERO
                    onChange(BigDecimal.ZERO, startDateToValue.value, dateToValue.value, currentScope())
                    return@BasicTextField
                }

                val converted = tryConvertStringToNumber(it)

                rawBudget = converted.join(third = false)
                budgetCache = converted.join().toBigDecimal()

                onChange(budgetCache, startDateToValue.value, dateToValue.value, currentScope())
            },
            textStyle = MaterialTheme.typography.headlineLarge.copy(
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                fontSize = MaterialTheme.typography.displayLarge.fontSize,
            ),
            visualTransformation = visualTransformationAsCurrency(
                context,
                currency = ExtendCurrency.none(),
                hintColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = { keyboardController?.hide() }
            ),
            modifier = Modifier.focusRequester(focusRequester),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            decorationBox = { input ->
                Column {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f),
                        shape = MaterialTheme.shapes.extraLarge,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 28.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!isFocused && rawBudget.isEmpty()) {
                                Text(
                                    text = "0",
                                    style = MaterialTheme.typography.displayLarge.copy(
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                            .copy(alpha = 0.32f),
                                        textAlign = TextAlign.Center,
                                    ),
                                )
                            }
                            input()
                        }
                    }
                }
            },
        )

        LaunchedEffect(Unit) {
            if (forceChange) focusRequester.requestFocus()
        }

        BudgetPresetRow(
            selected = periodPreset,
            onSelect = { preset ->
                periodPreset = preset
                val start = startDateToValue.value?.toLocalDate() ?: LocalDate.now()
                presetFinishDate(preset, start)?.let { finish ->
                    dateToValue.value = finish.toDate()
                }
                onChange(budgetCache, startDateToValue.value, dateToValue.value, currentScope())
            },
        )

        ButtonRow(
            icon = painterResource(R.drawable.ic_calendar),
            text = if (days > 0) {
                val selectedDate = dateToValue.value ?: startDateToValue.value ?: Date()
                String.format(
                    pluralStringResource(R.plurals.finish_date_label, days),
                    prettyDate(selectedDate, showTime = false, forceShowDate = true, shortMonth = true),
                    days,
                )
            } else {
                stringResource(R.string.finish_date_not_select)
            },
            onClick = {
                appViewModel.openSheet(PathState(
                    name = FINISH_DATE_SELECTOR_SHEET,
                    args = mapOf(
                        "initialDate" to dateToValue.value?.takeIf { it.time > 0L },
                        "initialStartDate" to startDateToValue.value?.takeIf { it.time > 0L },
                    ),
                    callback = { result ->
                        if (!result.containsKey("finishDate")) return@PathState

                        val finishDate = result["finishDate"] as? Date ?: return@PathState
                        val startDate = result["startDate"] as? Date ?: startDateToValue.value

                        startDateToValue.value = startDate
                        dateToValue.value = finishDate

                        onChange(budgetCache, startDateToValue.value, dateToValue.value, currentScope())
                    }
                ))
            },
        )

        // Also shown when a restored/hidden scope is set, so it can always be cleared.
        if ((multiAccountEnabled && accounts.size > 1) || selectedAccountIds.isNotEmpty()) {
            ButtonRow(
                icon = painterResource(R.drawable.ic_person),
                text = stringResource(R.string.budget_scope_accounts),
                endCaption = if (selectedAccountIds.isEmpty()) {
                    stringResource(R.string.budget_scope_all_accounts)
                } else {
                    pluralStringResource(
                        R.plurals.budget_scope_accounts_selected,
                        selectedAccountIds.size,
                        selectedAccountIds.size,
                    )
                },
                onClick = { showAccountPicker = true },
            )
        }

        if (periodTransactions.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            InfoCallout(text = stringResource(R.string.tools_filters_hint))
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.tools_filter_preview_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(
                    R.string.tools_filter_preview_summary,
                    filteredPreview.includedCount,
                    filteredPreview.totalCount,
                    numberFormat(context, filteredPreview.total, currency, exact = true).trim(),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showAccountPicker) {
        BudgetAccountPickerDialog(
            accounts = accounts,
            selected = selectedAccountIds,
            onDismiss = { showAccountPicker = false },
            onSelectionChange = { ids ->
                selectedAccountIds = ids
                onChange(budgetCache, startDateToValue.value, dateToValue.value, currentScope())
            },
        )
    }
}

@Composable
fun UseLastSuggestionChip(
    visible: Boolean,
    onClick: () -> Unit
) {
    val localDensity = LocalDensity.current

    Row(
        modifier = Modifier
            .height(32.dp)
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(
                tween(durationMillis = 150)
            ) + slideInHorizontally(
                tween(
                    durationMillis = 150,
                    easing = EaseInOutQuad,
                )
            ) { with(localDensity) { 10.dp.toPx().toInt() } },
            exit = fadeOut(
                tween(durationMillis = 150)
            ) + slideOutHorizontally(
                tween(
                    durationMillis = 150,
                    easing = EaseInOutQuad,
                )
            ) { with(localDensity) { 10.dp.toPx().toInt() } },
        ) {
            SuggestionChip(
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_autorenew),
                        tint = MaterialTheme.colorScheme.primary,
                        contentDescription = null,
                    )
                },
                label = {
                    Text(text = stringResource(R.string.use_last))
                },
                onClick = {
                    onClick()
                }
            )
        }
    }
}

@Composable
fun SuggestedBudgetChip(
    suggested: BigDecimal?,
    onClick: () -> Unit,
) {
    val localDensity = LocalDensity.current
    val currency by hiltViewModel<SpendsViewModel>().currency.collectAsStateWithLifecycle()
    val formatted = remember(suggested, currency) {
        if (suggested == null) return@remember ""
        val df = DecimalFormat("#,##0.##")
        val symbol = try {
            if (currency.value != null) java.util.Currency.getInstance(currency.value)?.symbol ?: "" else ""
        } catch (_: Exception) { "" }
        if (symbol.isNotEmpty()) "$symbol${df.format(suggested)}" else df.format(suggested)
    }

    Row(
        modifier = Modifier
            .height(32.dp)
    ) {
        AnimatedVisibility(
            visible = suggested != null && suggested > BigDecimal.ZERO,
            enter = fadeIn(
                tween(durationMillis = 150)
            ) + slideInHorizontally(
                tween(
                    durationMillis = 150,
                    easing = EaseInOutQuad,
                )
            ) { with(localDensity) { 10.dp.toPx().toInt() } },
            exit = fadeOut(
                tween(durationMillis = 150)
            ) + slideOutHorizontally(
                tween(
                    durationMillis = 150,
                    easing = EaseInOutQuad,
                )
            ) { with(localDensity) { 10.dp.toPx().toInt() } },
        ) {
            SuggestionChip(
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_equalizer),
                        tint = MaterialTheme.colorScheme.tertiary,
                        contentDescription = null,
                    )
                },
                label = {
                    Text(text = stringResource(R.string.suggested_budget, formatted))
                },
                onClick = {
                    if (suggested != null) onClick()
                }
            )
        }
    }
}

@Composable
private fun BudgetPresetRow(
    selected: String,
    onSelect: (String) -> Unit,
) {
    val presets = listOf(
        PERIOD_TYPE_DAILY to R.string.budget_preset_daily,
        PERIOD_TYPE_WEEKLY to R.string.budget_preset_weekly,
        PERIOD_TYPE_MONTHLY to R.string.budget_preset_monthly,
        PERIOD_TYPE_YEARLY to R.string.budget_preset_yearly,
        PERIOD_TYPE_CUSTOM to R.string.budget_preset_custom,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        presets.forEach { (preset, label) ->
            FilterChip(
                selected = selected == preset,
                onClick = { onSelect(preset) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}

@Composable
private fun BudgetAccountPickerDialog(
    accounts: List<Account>,
    selected: Set<Long>,
    onDismiss: () -> Unit,
    onSelectionChange: (Set<Long>) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.budget_scope_accounts_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.budget_scope_accounts_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.budget_scope_all_accounts)) },
                    trailingContent = {
                        RadioButton(
                            selected = selected.isEmpty(),
                            onClick = { onSelectionChange(emptySet()) },
                        )
                    },
                    modifier = Modifier.clickable { onSelectionChange(emptySet()) },
                )
                accounts.forEach { account ->
                    ListItem(
                        headlineContent = { Text(account.name) },
                        trailingContent = {
                            Checkbox(
                                checked = account.id in selected,
                                onCheckedChange = { checked ->
                                    onSelectionChange(
                                        if (checked) selected + account.id else selected - account.id
                                    )
                                },
                            )
                        },
                        modifier = Modifier.clickable {
                            onSelectionChange(
                                if (account.id in selected) selected - account.id else selected + account.id
                            )
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.apply))
            }
        },
    )
}

