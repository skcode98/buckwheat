package com.danilkinkin.buckwheat.wallet

import com.danilkinkin.buckwheat.ui.PrimaryAction
import com.danilkinkin.buckwheat.accounts.*
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.accounts.AccountColors
import com.danilkinkin.buckwheat.editor.EditorViewModel
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.base.Divider
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.billbreakdown.ui.BILL_ITEM_SEARCH_SHEET
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.normalizePeriodStart
import com.danilkinkin.buckwheat.data.budget.BudgetScope
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.di.TUTORS
import com.danilkinkin.buckwheat.analytics.ANALYTICS_SHEET
import com.danilkinkin.buckwheat.prediction.SPENDING_PREDICTION_SHEET
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.ui.LocalReduceMotion
import com.danilkinkin.buckwheat.ui.motionDuration
import com.danilkinkin.buckwheat.util.*
import java.math.BigDecimal
import java.util.*


const val WALLET_SHEET = "wallet"

@Composable
fun Wallet(
    forceChange: Boolean = false,
    activityResultRegistryOwner: ActivityResultRegistryOwner? = null,
    appViewModel: AppViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    editorViewModel: EditorViewModel = hiltViewModel(),
    onClose: () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val reduceMotion = LocalReduceMotion.current
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val budgetSaveFailedMsg = context.getString(R.string.budget_save_failed)
    val onBudgetError: (Throwable) -> Unit = { appViewModel.showSnackbar(budgetSaveFailedMsg) }

    val budget by spendsViewModel.budget.collectAsStateWithLifecycle()
    // Re-key on the loaded flow values: at cold start they are still null/zero, and
    // remember{} without a key would freeze the pre-load values (Apply stuck disabled,
    // phantom "changed" state). User edits mutate the cache, not the flow, so they survive.
    var budgetCache by remember(budget) { mutableStateOf(budget) }
    val allSpends by spendsViewModel.spends.collectAsStateWithLifecycle(initialValue = null)
    val startPeriodDate by spendsViewModel.startPeriodDate.collectAsStateWithLifecycle()
    val finishPeriodDate by spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()
    val dateToValue = remember(finishPeriodDate) { mutableStateOf(finishPeriodDate) }
    val startDateToValue = remember(startPeriodDate) { mutableStateOf<Date?>(startPeriodDate) }
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
    val storedScope by spendsViewModel.budgetScope.collectAsStateWithLifecycle()
    var scopeCache by remember(storedScope) { mutableStateOf<BudgetScope>(storedScope) }
    val spends by spendsViewModel.periodSpends.collectAsStateWithLifecycle()
    val accounts by spendsViewModel.accounts.collectAsStateWithLifecycle()
    val accountBalances by spendsViewModel.accountBalances.collectAsStateWithLifecycle()
    val multiAccountEnabled by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()
    val lastUsedAccountId by spendsViewModel.lastUsedAccountId.collectAsStateWithLifecycle()
    var showAccountPicker by remember { mutableStateOf(false) }
    val activeAccount = accounts.firstOrNull { it.id == lastUsedAccountId }
        ?: accounts.firstOrNull { it.isDefault }
        ?: accounts.firstOrNull()

    fun selectAccount(accountId: Long) {
        spendsViewModel.setLastUsedAccountId(accountId)
        editorViewModel.currentAccountId.value = accountId
        editorViewModel.currentPaymentMethod.value = accounts.firstOrNull { it.id == accountId }?.preferredMethod()
        showAccountPicker = false
    }

    val openConfirmFinishBudgetDialog = remember { mutableStateOf(false) }
    // Set by the paused-budget banner: the constructor confirmation re-applies the
    // budget (and its currency) instead of merely changing the amount.
    val reapplyRequested by spendsViewModel.requireReapplyBudget.collectAsStateWithLifecycle()

    val navigationBarHeight = LocalWindowInsets.current.calculateBottomPadding()
        .coerceAtLeast(16.dp)

    val isChange = (
            budgetCache != budget
                    || startDateToValue.value != startPeriodDate
                    || dateToValue.value != finishPeriodDate
                    || scopeCache != storedScope
            )

    val finishDate = finishPeriodDate
    var isEdit by remember(startPeriodDate, finishPeriodDate, forceChange) {
        mutableStateOf(
            (finishDate != null && isSameDay(
                startPeriodDate.time,
                finishDate.time
            ))
                    || forceChange
        )
    }

    val offset = with(LocalDensity.current) { 50.dp.toPx().toInt() }

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            val days = dateToValue.value?.let { countDaysToToday(it) } ?: 0

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!forceChange && isEdit) {
                    IconButton(
                        onClick = {
                            isEdit = false
                            spendsViewModel.cancelReapplyBudget()
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.cancel),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.size(48.dp))
                }
                Text(
                    text = if (isChange || isEdit) {
                        stringResource(R.string.wallet_edit_title)
                    } else {
                        stringResource(R.string.wallet_title)
                    },
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (!isEdit) {
                    FilledTonalIconButton(
                        onClick = { isEdit = true },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_edit),
                            contentDescription = stringResource(R.string.edit),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.size(48.dp))
                }
            }
            if (multiAccountEnabled && accounts.size > 1 && activeAccount != null) {
                Surface(
                    onClick = { showAccountPicker = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = AccountColors.colorForAccount(activeAccount).copy(alpha = 0.16f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(AccountColors.iconForAccount(activeAccount)),
                                    contentDescription = null,
                                    tint = AccountColors.colorForAccount(activeAccount),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.account_switch_title),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = activeAccount.name,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_down),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (showAccountPicker) {
                AlertDialog(
                    onDismissRequest = { showAccountPicker = false },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 0.dp,
                    title = {
                        Text(
                            stringResource(R.string.account_switch_title),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                    },
                    text = {
                        Column(
                            modifier = Modifier
                                .heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            accounts.forEach { account ->
                                val isActive = account.id == activeAccount?.id
                                Surface(
                                    onClick = { selectAccount(account.id) },
                                    shape = MaterialTheme.shapes.large,
                                    color = if (isActive) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    contentColor = if (isActive) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                ) {
                                    ListItem(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                                        leadingContent = {
                                            Surface(
                                                color = if (isActive) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f)
                                                } else {
                                                    AccountColors.colorForAccount(account).copy(alpha = 0.16f)
                                                },
                                                shape = MaterialTheme.shapes.medium,
                                                modifier = Modifier.size(40.dp),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        painter = painterResource(
                                                            AccountColors.iconForAccount(account),
                                                        ),
                                                        contentDescription = null,
                                                        tint = if (isActive) {
                                                            MaterialTheme.colorScheme.onPrimaryContainer
                                                        } else {
                                                            AccountColors.colorForAccount(account)
                                                        },
                                                    )
                                                }
                                            }
                                        },
                                        headlineContent = {
                                            Text(
                                                text = account.name,
                                                style = MaterialTheme.typography.bodyLarge.copy(
                                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                                ),
                                            )
                                        },
                                        supportingContent = {
                                            Text(
                                                text = numberFormat(
                                                    context,
                                                    accountBalances[account.id] ?: account.initialBalance,
                                                    account.currencyCode.takeIf { it.isNotBlank() }
                                                        ?.let { ExtendCurrency.getInstance(it) } ?: currency,
                                                ),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (isActive) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                            )
                                        },
                                        trailingContent = {
                                            RadioButton(
                                                selected = isActive,
                                                onClick = { selectAccount(account.id) },
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showAccountPicker = false }) {
                            Text(stringResource(R.string.cancel))
                        }
                    },
                )
            }
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = navigationBarHeight)
            ) {
                AnimatedContent(
                    targetState = isEdit,
                    transitionSpec = {
                        if (targetState && !initialState) {
                            (slideInHorizontally(
                                tween(durationMillis = motionDuration(reduceMotion, 150))
                            ) { offset } + fadeIn(
                                tween(durationMillis = motionDuration(reduceMotion, 150))
                            )).togetherWith(slideOutHorizontally(
                                tween(durationMillis = motionDuration(reduceMotion, 150))
                            ) { -offset } + fadeOut(
                                tween(durationMillis = motionDuration(reduceMotion, 150))
                            ))
                        } else {
                            (slideInHorizontally(
                                tween(durationMillis = motionDuration(reduceMotion, 150))
                            ) { -offset } + fadeIn(
                                tween(durationMillis = motionDuration(reduceMotion, 150))
                            )).togetherWith(slideOutHorizontally(
                                tween(durationMillis = motionDuration(reduceMotion, 150))
                            ) { offset } + fadeOut(
                                tween(durationMillis = motionDuration(reduceMotion, 150))
                            ))
                        }.using(
                            SizeTransform(
                                clip = true,
                                sizeAnimationSpec = { _, _ -> tween(durationMillis = motionDuration(reduceMotion, 350)) }
                            )
                        )
                    }
                ) { targetIsEdit ->
                    if (targetIsEdit) {
                        BudgetConstructor(
                            forceChange = forceChange || reapplyRequested,
                            onChange = { newBudget, startDate, finishDate, scope ->
                                budgetCache = newBudget
                                startDateToValue.value = startDate
                                dateToValue.value = finishDate
                                scopeCache = scope
                            }
                        )
                    } else {
                        BudgetSummary(
                            onForecast = { appViewModel.openSheet(PathState(FORECAST_SHEET)) },
                            onPrediction = { appViewModel.openSheet(PathState(SPENDING_PREDICTION_SHEET)) },
                            onEdit = {
                                isEdit = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            onReapply = {
                                spendsViewModel.reapplyBudget()
                                isEdit = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                        )
                    }
                }
                ButtonRow(
                    icon = painterResource(R.drawable.ic_currency),
                    text = stringResource(R.string.in_currency_label),
                    onClick = {
                        appViewModel.openSheet(PathState(CURRENCY_EDITOR))
                    },
                    endCaption = when (val c = currency) {
                        else -> when (c.type) {
                            ExtendCurrency.Type.FROM_LIST -> if (c.value != null) "${
                                Currency.getInstance(
                                    c.value
                                ).displayName.titleCase()
                            } (${
                                Currency.getInstance(
                                    c.value
                                ).symbol
                            })" else ""
                            ExtendCurrency.Type.CUSTOM -> c.value ?: ""
                            else -> ""
                        }
                    },
                )
                AnimatedVisibility(
                    visible = !isChange && !isEdit,
                    enter = fadeIn(
                        tween(durationMillis = motionDuration(reduceMotion, 350))
                    ) + expandVertically(
                        expandFrom = Alignment.Bottom,
                        animationSpec = tween(durationMillis = motionDuration(reduceMotion, 350))
                    ),
                    exit = fadeOut(
                        tween(durationMillis = motionDuration(reduceMotion, 350))
                    ) + shrinkVertically(
                        shrinkTowards = Alignment.Bottom,
                        animationSpec = tween(durationMillis = motionDuration(reduceMotion, 350))
                    ),
                ) {
                    Column {
                        if (spends?.isNotEmpty() == true) {
                            ButtonRow(
                                icon = painterResource(R.drawable.ic_analytics),
                                text = stringResource(R.string.view_analytics),
                                onClick = {
                                    appViewModel.openSheet(PathState(ANALYTICS_SHEET))
                                }
                            )
                        }

                        ButtonRow(
                            icon = painterResource(R.drawable.ic_receipt),
                            text = stringResource(R.string.bill_items_title),
                            onClick = {
                                appViewModel.openSheet(PathState(BILL_ITEM_SEARCH_SHEET))
                            }
                        )

                        val exportCSVLaunch = rememberExportCSV(
                            activityResultRegistryOwner = activityResultRegistryOwner
                        )

                        ButtonRow(
                            icon = painterResource(R.drawable.ic_file_download),
                            text = stringResource(R.string.export_to_csv),
                            onClick = { exportCSVLaunch() }
                        )

                        CompositionLocalProvider(
                            LocalContentColor provides MaterialTheme.colorScheme.error
                        ) {
                            ButtonRow(
                                icon = painterResource(R.drawable.ic_close),
                                text = stringResource(R.string.finish_early),
                                onClick = {
                                    openConfirmFinishBudgetDialog.value = true
                                }
                            )
                        }
                    }
                }
                AnimatedVisibility(
                    visible = isChange || isEdit,
                    enter = fadeIn(
                        tween(durationMillis = motionDuration(reduceMotion, 350))
                    ) + expandVertically(
                        expandFrom = Alignment.Bottom,
                        animationSpec = tween(durationMillis = motionDuration(reduceMotion, 350))
                    ),
                    exit = fadeOut(
                        tween(durationMillis = motionDuration(reduceMotion, 350))
                    ) + shrinkVertically(
                        shrinkTowards = Alignment.Bottom,
                        animationSpec = tween(durationMillis = motionDuration(reduceMotion, 350))
                    ),
                ) {
                    Column {
                        Divider()
                        val finish = dateToValue.value
                        val transactions = allSpends
                        val dailyPreview = if (finish != null && transactions != null) {
                            val today = Date()
                            val start = normalizePeriodStart(
                                startDateToValue.value ?: today, finish, today,
                            )
                            previewDailyBudget(
                                budget = budgetCache,
                                transactions = transactions,
                                start = start.toLocalDate(),
                                finish = finish.toLocalDate(),
                                days = days,
                                accountIds = parseAccountIds(scopeCache.accountIds),
                                defaultAccountId = AccountBalances.defaultAccountId(accounts),
                            )
                        } else null
                        Total(
                            budget = budgetCache,
                            dailyPreview = dailyPreview,
                            days = days,
                            currency = currency ?: ExtendCurrency.none(),
                        )
                        PrimaryAction(
                            onClick = {
                                val currentSpends = spends
                                val currentDateToValue = dateToValue.value
                                val currentCurrency = currency
                                if (currentDateToValue != null) {
                                    spendsViewModel.changeDisplayCurrency(currentCurrency)

                                    val newStartDate = startDateToValue.value
                                        ?.takeIf { it.time > 0L }

                                    if (currentSpends?.isNotEmpty() == true && !forceChange && !reapplyRequested) {
                                        spendsViewModel.changeBudget(
                                            budgetCache,
                                            currentDateToValue,
                                            newStartDate,
                                            scopeCache,
                                            onError = onBudgetError,
                                        )
                                    } else {
                                        spendsViewModel.setBudget(
                                            budgetCache,
                                            currentDateToValue,
                                            newStartDate,
                                            scopeCache,
                                            onError = onBudgetError,
                                        )
                                        appViewModel.activateTutorial(TUTORS.OPEN_WALLET)
                                    }
                                }

                                spendsViewModel.cancelReapplyBudget()
                                onClose()
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(60.dp)
                                .padding(horizontal = 16.dp),
                            enabled = dateToValue.value?.let { countDaysToToday(it) > 0 } == true && budgetCache > BigDecimal(
                                0
                            )
                        ) {
                            Text(
                                text = if (spends?.isNotEmpty() == true && !forceChange && !reapplyRequested) {
                                    stringResource(R.string.change_budget)
                                } else {
                                    stringResource(R.string.apply)
                                },
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_forward),
                                contentDescription = null,
                            )
                        }
                    }
                }
            }
        }
    }

    if (openConfirmFinishBudgetDialog.value) {
        ConfirmFinishEarlyDialog(
            onConfirm = {
                spendsViewModel.finishBudget()

                onClose()
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            },
            onClose = { openConfirmFinishBudgetDialog.value = false },
        )
    }
}

@Preview
@Composable
fun PreviewWallet() {
    BuckwheatTheme {
        Wallet()
    }
}
