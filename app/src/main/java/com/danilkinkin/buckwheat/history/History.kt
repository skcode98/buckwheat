package com.danilkinkin.buckwheat.history

import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.transactionMatchesCategory
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.di.TUTORIAL_STAGE
import com.danilkinkin.buckwheat.di.TUTORS
import com.danilkinkin.buckwheat.editor.EditorViewModel
import com.danilkinkin.buckwheat.analytics.WholeBudgetCard
import com.danilkinkin.buckwheat.settings.CategoriesManagementViewModel
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.toLocalDate
import androidx.compose.runtime.derivedStateOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.time.LocalDate
import java.util.*

@Composable
fun History(
    modifier: Modifier = Modifier,
    spendsViewModel: SpendsViewModel = viewModel(),
    appViewModel: AppViewModel = viewModel(),
    editorViewModel: EditorViewModel = viewModel(),
    readOnly: Boolean = false,
    onClose: () -> Unit = {},
    searchQuery: String = "",
    onlyDay: LocalDate? = null,
    onlyCategoryKey: CategoryKey? = null,
    showAllPeriods: Boolean = false,
) {
    val scrollState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val categoriesViewModel: CategoriesManagementViewModel = hiltViewModel()
    val allCategories by categoriesViewModel.allCategories.collectAsStateWithLifecycle()
    val categoryEmojis = remember(allCategories) {
        allCategories.associate { it.name to it.emoji }
    }

    val budget = spendsViewModel.budget.collectAsStateWithLifecycle()
    val currency = spendsViewModel.currency.collectAsStateWithLifecycle()
    val startPeriodDate = spendsViewModel.startPeriodDate.collectAsStateWithLifecycle()
    val finishPeriodDate = spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()
    val scrollToBottom = remember { mutableStateOf(true) }
    val tutorial by appViewModel.getTutorialStage(TUTORS.SWIPE_EDIT_SPENT).collectAsStateWithLifecycle()
    var isUserTrySwipe by remember { mutableStateOf(false) }

    val allSpends by spendsViewModel.spends.collectAsStateWithLifecycle(emptyList())
    val periodSpends by spendsViewModel.periodSpends.collectAsStateWithLifecycle()
    val archivedTransactions by spendsViewModel.archivedTransactions.collectAsStateWithLifecycle()
    val accounts by spendsViewModel.accounts.collectAsStateWithLifecycle()
    val accountNames = remember(accounts) { accounts.associate { it.id to it.name } }

    val sourceSpends = if (onlyCategoryKey != null && showAllPeriods) allSpends else periodSpends

    val historyList = derivedStateOf {
        loadHistoryRowsSync(
            periodSpends = sourceSpends,
            archivedTransactions = archivedTransactions,
            searchQuery = searchQuery,
            onlyDay = onlyDay,
            onlyCategoryKey = onlyCategoryKey,
        )
    }

    DisposableEffect(Unit) {
        appViewModel.lockSwipeable.value = false
        scrollToBottom.value = true

        onDispose {
            appViewModel.lockSwipeable.value = false

            if (historyList.value.isNotEmpty() && isUserTrySwipe) {
                appViewModel.passTutorial(TUTORS.SWIPE_EDIT_SPENT)
            }

        }
    }

    val fapScale by animateFloatAsState(
        targetValue = if (appViewModel.lockSwipeable.value) 1f else 0f,
        animationSpec = TweenSpec(250),
    )

    val animatedList = updateAnimatedItemsState(newList = historyList.value)

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LazyColumn(
                reverseLayout = true,
                state = scrollState
            ) {

                item("spacer-2") {
                    Spacer(modifier = Modifier.height(2.dp))
                }

                item("end-checker") {
                    DisposableEffect(Unit) {
                        appViewModel.lockSwipeable.value = false

                        onDispose {
                            appViewModel.lockSwipeable.value = true
                        }
                    }
                }

                item("spacer") {
                    Spacer(modifier = Modifier.height(18.dp))
                }

                animatedItemsIndexed(
                    state = animatedList.value,
                ) { _, row ->
                    DayCard(
                        modifier = Modifier.padding(vertical = 6.dp),
                        day = row.day,
                        transactions = row.transactions,
                        dayTotal = row.dayTotal ?: BigDecimal.ZERO,
                        firstTransactionIndex = row.firstTransactionIndex,
                        currency = currency.value,
                        categoryEmojis = categoryEmojis,
                        accountNames = accountNames,
                        readOnly = readOnly,
                        onEdit = { transaction ->
                            editorViewModel.startEditingSpent(transaction)
                            onClose()
                        },
                        onDelete = { transaction ->
                            spendsViewModel.removeSpent(transaction)
                        },
                        onCopy = { transaction ->
                            clipboard.setText(
                                AnnotatedString(
                                    buildSpendCopyText(
                                        amount = numberFormat(
                                            context = context,
                                            transaction.value,
                                            currency = currency.value,
                                        ),
                                        comment = transaction.comment,
                                    )
                                )
                            )
                            appViewModel.showSnackbar(
                                context.getString(R.string.history_actions_copied)
                            )
                        },
                        onSwipeEdit = { transaction ->
                            editorViewModel.startEditingSpent(transaction)
                            onClose()
                        },
                        onSwipeDelete = { transaction ->
                            spendsViewModel.removeSpent(transaction)
                        },
                        onTriedSwipe = { isUserTrySwipe = true },
                        showTutorial = { globalIndex ->
                            globalIndex == 2 && tutorial === TUTORIAL_STAGE.READY_TO_SHOW
                        },
                    )
                }

                if (!readOnly) {
                    item("budget-info") {
                        WholeBudgetCard(
                            modifier = Modifier.padding(top = 16.dp, start = 16.dp, end = 16.dp),
                            budget = budget.value,
                            currency = currency.value,
                            startDate = startPeriodDate.value,
                            finishDate = finishPeriodDate.value,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            ),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(
                                    LocalWindowInsets.current.calculateTopPadding()
                                )
                        )
                    }
                }
            }

            if (historyList.value.isEmpty()) {
                NoSpends(Modifier.weight(1f))
            }
        }

        if (!readOnly) {
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                FloatingActionButton(
                    modifier = Modifier
                        .padding(end = 24.dp, bottom = 32.dp)
                        .scale(fapScale),
                    onClick = {
                        coroutineScope.launch {
                            scrollState.animateScrollToItem(0)
                        }
                    },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_down),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize)
                    )

                }
            }
        }
    }
}

@Preview
@Composable
private fun PreviewDefault() {
    BuckwheatTheme {
        History()
    }
}

internal fun composeHistoryRows(
    periodSpends: List<Transaction>,
    archivedTransactions: List<ArchivedTransaction>,
    searchQuery: String,
    onlyDay: LocalDate? = null,
    onlyCategoryKey: CategoryKey? = null,
    toDay: (Date) -> LocalDate = { it.toLocalDate() },
): List<RowEntity> {
    val searching = searchQuery.isNotBlank()

    val entries = buildList {
        periodSpends.forEach { tx ->
            if (tx.type == TransactionType.SPENT) {
                add(
                    HistoryEntry(
                        "spent-${tx.uid}",
                        tx.date,
                        toDay(tx.date),
                        tx.value,
                        tx.comment,
                        tx,
                    )
                )
            }
        }
        if (searching || onlyCategoryKey != null) {
            archivedTransactions.forEach { tx ->
                if (tx.type == TransactionType.SPENT) {
                    add(
                        HistoryEntry(
                            "spent-archived-${tx.uid}",
                            tx.date,
                            toDay(tx.date),
                            tx.value,
                            tx.comment,
                            tx.toTransaction(),
                        )
                    )
                }
            }
        }
    }.filter { entry ->
        (!searching || entry.comment.contains(searchQuery, ignoreCase = true)) &&
            (onlyDay == null || entry.day.isEqual(onlyDay)) &&
            (onlyCategoryKey == null || transactionMatchesCategory(entry.transaction, onlyCategoryKey))
    }.sortedBy { it.date }

    if (entries.isEmpty()) return emptyList()

    val grouped = entries.groupBy { it.day }
    var firstTransactionIndex = 0
    return grouped.keys.sorted().map { day ->
        val dayEntries = grouped.getValue(day)
        val card = RowEntity(
            key = "day-$day",
            day = day,
            transactions = dayEntries.map { it.transaction },
            firstTransactionIndex = firstTransactionIndex,
            dayTotal = dayEntries.sumOf { it.value },
        )
        firstTransactionIndex += dayEntries.size
        card
    }.reversed()
}

internal fun loadHistoryRowsSync(
    periodSpends: List<Transaction>,
    archivedTransactions: List<ArchivedTransaction>,
    searchQuery: String,
    onlyDay: LocalDate? = null,
    onlyCategoryKey: CategoryKey? = null,
    toDay: (Date) -> LocalDate = { it.toLocalDate() },
): List<RowEntity> {
    return composeHistoryRows(
        periodSpends = periodSpends,
        archivedTransactions = archivedTransactions,
        searchQuery = searchQuery,
        onlyDay = onlyDay,
        onlyCategoryKey = onlyCategoryKey,
        toDay = toDay,
    )
}

internal suspend fun loadHistoryRows(
    dispatcher: CoroutineDispatcher,
    periodSpends: List<Transaction>,
    archivedTransactions: List<ArchivedTransaction>,
    searchQuery: String,
    onlyDay: LocalDate? = null,
    onlyCategoryKey: CategoryKey? = null,
    toDay: (Date) -> LocalDate = { it.toLocalDate() },
): List<RowEntity> = withContext(dispatcher) {
    loadHistoryRowsSync(
        periodSpends = periodSpends,
        archivedTransactions = archivedTransactions,
        searchQuery = searchQuery,
        onlyDay = onlyDay,
        onlyCategoryKey = onlyCategoryKey,
        toDay = toDay,
    )
}

private data class HistoryEntry(
    val key: String,
    val date: Date,
    val day: LocalDate,
    val value: BigDecimal,
    val comment: String,
    val transaction: Transaction,
)
