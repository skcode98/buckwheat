package com.danilkinkin.buckwheat.wallet

import androidx.compose.animation.*
import androidx.compose.animation.core.EaseInOutQuad
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
    onChange: (budget: BigDecimal, startDate: Date?, finishDate: Date?) -> Unit = { _, _, _ -> },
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

    var rawBudget by remember(budget) {
        if (budget.isZero()) {
            return@remember mutableStateOf("")
        }

        val restBudget =
            (budget - spent - spentFromDailyBudget)
                .setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString()

        val converted = if (restBudget != "0") {
            tryConvertStringToNumber(restBudget)
        } else {
            Triple("", "0", "")
        }

        mutableStateOf(converted.first + converted.second)
    }
    var budgetCache by remember(budget) {
        val restBudget =
            (budget - spent - spentFromDailyBudget)
                .setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString()

        mutableStateOf(BigDecimal(restBudget))
    }
    val dateToValue = remember { mutableStateOf(finishPeriodDate) }
    val startDateToValue = remember { mutableStateOf<Date?>(startPeriodDate) }
    val showUseSuggestion by remember {
        derivedStateOf {
            val useBudget = budget != budgetCache && !budget.isZero()

            val length = if (finishPeriodDate !== null) {
                countDays(
                    finishPeriodDate!!,
                    startPeriodDate,
                )
            } else {
                0
            }
            val finishDate = LocalDate.now().plusDays(length.toLong() - 1).toDate()

            val useDate = length != 0
                    && (finishPeriodDate == null || !isSameDay(
                finishDate.time,
                finishPeriodDate!!.time
            ))

            useBudget || useDate
        }
    }

    val keyboardController = LocalSoftwareKeyboardController.current

    val suggestedBudget by spendsViewModel.suggestedBudget.collectAsStateWithLifecycle()

    Column {
        val days = if (dateToValue.value != null) countDaysToToday(dateToValue.value!!) else 0

        Row(
            modifier = Modifier.padding(start = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            UseLastSuggestionChip(
                visible = showUseSuggestion,
                onClick = {
                    rawBudget =
                        if (!budget.isZero()) {
                            tryConvertStringToNumber(budget.toString()).join(
                                third = false
                            )
                        } else {
                            Triple("", "0", "").join(third = false)
                        }

                    budgetCache = budget

                    // finishPeriodDate can be null while the chip shows via useBudget alone
                    // (budget set, no finish date yet): keep the current date then.
                    val finish = finishPeriodDate
                    val finishDate = if (finish !== null) {
                        val length = countDays(finish, startPeriodDate)
                        LocalDate.now().plusDays(length.toLong() - 1).toDate()
                    } else {
                        dateToValue.value
                    }

                    dateToValue.value = finishDate

                    onChange(
                        budgetCache,
                        startDateToValue.value,
                        finishDate,
                    )

                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            )

            SuggestedBudgetChip(
                suggested = suggestedBudget,
                onClick = { amount ->
                    rawBudget = tryConvertStringToNumber(amount.toString()).join(third = false)
                    budgetCache = amount
                    onChange(budgetCache, startDateToValue.value, dateToValue.value)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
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
                    onChange(BigDecimal.ZERO, startDateToValue.value, dateToValue.value)
                    return@BasicTextField
                }

                val converted = tryConvertStringToNumber(it)

                rawBudget = converted.join(third = false)
                budgetCache = converted.join().toBigDecimal()

                onChange(budgetCache, startDateToValue.value, dateToValue.value)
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

        ButtonRow(
            icon = painterResource(R.drawable.ic_calendar),
            text = if (days > 0) {
                String.format(
                    pluralStringResource(R.plurals.finish_date_label, days),
                    prettyDate(dateToValue.value!!, showTime = false, forceShowDate = true, shortMonth = true),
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

                        onChange(budgetCache, startDateToValue.value, dateToValue.value)
                    }
                ))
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
    onClick: (BigDecimal) -> Unit,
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
                    if (suggested != null) onClick(suggested)
                }
            )
        }
    }
}

