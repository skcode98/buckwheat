package com.danilkinkin.buckwheat.history

import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.analytics.WholeBudgetCard
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.billbreakdown.ui.BILL_BREAKDOWN_SHEET
import com.danilkinkin.buckwheat.billbreakdown.ui.BILL_ITEM_SEARCH_SHEET
import com.danilkinkin.buckwheat.capture.CaptureListFilter
import com.danilkinkin.buckwheat.capture.PENDING_CAPTURES_SHEET
import com.danilkinkin.buckwheat.capture.PendingCapturesViewModel
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.transactionMatchesCategory
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.di.TUTORIAL_STAGE
import com.danilkinkin.buckwheat.di.TUTORS
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.settings.CardLayout
import com.danilkinkin.buckwheat.settings.HOME_CARD_DEFAULT_ORDER
import com.danilkinkin.buckwheat.settings.HomeCard
import com.danilkinkin.buckwheat.editor.EditorViewModel
import com.danilkinkin.buckwheat.settings.CategoriesManagementViewModel
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.LocalCategoryOverrides
import com.danilkinkin.buckwheat.ui.motionSpec
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.time.LocalDate
import java.util.*
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun History(
    modifier: Modifier = Modifier,
    spendsViewModel: SpendsViewModel = viewModel(),
    appViewModel: AppViewModel = viewModel(),
    editorViewModel: EditorViewModel = viewModel(),
    pendingCapturesViewModel: PendingCapturesViewModel = hiltViewModel(),
    readOnly: Boolean = false,
    onClose: () -> Unit = {},
    searchQuery: String = "",
    onlyDay: LocalDate? = null,
    onlyCategoryKey: CategoryKey? = null,
    showAllPeriods: Boolean = false,
    amountMin: BigDecimal? = null,
    amountMax: BigDecimal? = null,
    dateFrom: LocalDate? = null,
    dateTo: LocalDate? = null,
    tagWords: String = "",
) {
    val scrollState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    // Home card layout (Settings > Preferences > Home & analytics cards). Defaults keep
    // today's set and order, so nothing changes until the user edits it.
    val settingsRepository = remember { SettingsRepository(context) }
    val homeCards by remember { settingsRepository.getHomeCardsLayout() }
        .collectAsStateWithLifecycle(initialValue = CardLayout.defaultLayout(HOME_CARD_DEFAULT_ORDER))
    // Privacy: masks amounts in the passive list below. Off by default.
    val blurAmounts by remember { settingsRepository.isBlurRecentsAmountsEnabled() }
        .collectAsStateWithLifecycle(initialValue = false)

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
    val allAccounts by spendsViewModel.allAccounts.collectAsStateWithLifecycle()
    val multiAccountEnabled by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()
    val openCaptureCount by pendingCapturesViewModel.count.collectAsStateWithLifecycle()
    val needsReviewCaptureCount by pendingCapturesViewModel.needsReviewCount.collectAsStateWithLifecycle()
    // Archived accounts keep their names too (their spends stay labelled in history).
    val accountNames = remember(allAccounts) { allAccounts.associate { it.id to it.name } }

    val rawSourceSpends = if (onlyCategoryKey != null && showAllPeriods) allSpends else periodSpends
    val sourceSpends = remember(rawSourceSpends, amountMin, amountMax) {
        if (amountMin == null && amountMax == null) rawSourceSpends
        else rawSourceSpends.filter { tx ->
            (amountMin == null || tx.value >= amountMin) && (amountMax == null || tx.value <= amountMax)
        }
    }
    val filteredArchivedTransactions = remember(archivedTransactions, amountMin, amountMax) {
        if (amountMin == null && amountMax == null) archivedTransactions
        else archivedTransactions.filter { tx ->
            (amountMin == null || tx.value >= amountMin) && (amountMax == null || tx.value <= amountMax)
        }
    }

    // Bulk selection (Item 4): only current-period transactions are selectable. Archived
    // rows share the uid space of a different table, so they are excluded by construction.
    var selectionMode by remember { mutableStateOf(false) }
    var selectedUids by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var showBulkCategoryDialog by remember { mutableStateOf(false) }
    val selectableUids = remember(sourceSpends) { sourceSpends.map { it.uid }.toSet() }
    val selectedBulkTransactions = remember(sourceSpends, selectedUids) {
        BulkSelection.selectedTransactions(sourceSpends, selectedUids)
            .filter { it.type == TransactionType.SPENT }
    }
    val selectedBulkTotal = remember(selectedBulkTransactions) {
        selectedBulkTransactions.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
    }

    // Rows are grouped/sorted off the main thread (large histories janked in
    // composition before); amount filters also search archived periods.
    // The producer starts with emptyList(); a loading flag keeps the empty state
    // from flashing while the first computation runs.
    var historyLoading by remember { mutableStateOf(true) }
    val historyRows by produceState(
        initialValue = emptyList(),
        sourceSpends,
        filteredArchivedTransactions,
        searchQuery,
        onlyDay,
        onlyCategoryKey,
        amountMin,
        amountMax,
        dateFrom,
        dateTo,
        tagWords,
    ) {
        historyLoading = true
        value = withContext(Dispatchers.IO) {
            loadHistoryRowsSync(
                periodSpends = sourceSpends,
                archivedTransactions = filteredArchivedTransactions,
                searchQuery = searchQuery,
                onlyDay = onlyDay,
                onlyCategoryKey = onlyCategoryKey,
                dateFrom = dateFrom,
                dateTo = dateTo,
                tagWords = tagWords,
                includeArchived = amountMin != null || amountMax != null ||
                    dateFrom != null || dateTo != null || tagWords.isNotBlank(),
            )
        }
        historyLoading = false
    }

    LaunchedEffect(historyRows) {
        val pruned = BulkSelection.prune(selectedUids, selectableUids)
        if (pruned != selectedUids) selectedUids = pruned
    }

    val visibleSelectableUids = remember(historyRows, selectableUids) {
        historyRows.flatMap { it.transactions }
            .filter { it.uid in selectableUids }
            .map { it.uid }
    }

    fun exitSelectionMode() {
        selectionMode = false
        selectedUids = BulkSelection.clear()
    }

    DisposableEffect(Unit) {
        appViewModel.lockSwipeable.value = false
        scrollToBottom.value = true

        onDispose {
            appViewModel.lockSwipeable.value = false

            if (historyRows.isNotEmpty() && isUserTrySwipe) {
                appViewModel.passTutorial(TUTORS.SWIPE_EDIT_SPENT)
            }

        }
    }

    val fapScale by animateFloatAsState(
        targetValue = if (appViewModel.lockSwipeable.value) 1f else 0f,
        animationSpec = motionSpec(TweenSpec(250)),
    )

    val animatedList = updateAnimatedItemsState(newList = historyRows)

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selectionMode && !readOnly) {
                // Expanded history panel runs edge-to-edge; keep the bar below the status bar.
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { exitSelectionMode() }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = stringResource(R.string.cancel),
                            )
                        }
                        Text(
                            text = stringResource(
                                R.string.bulk_selected_count_total,
                                selectedUids.size,
                                numberFormat(context, selectedBulkTotal, currency.value),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                selectedUids = BulkSelection.selectAll(
                                    selectedUids,
                                    visibleSelectableUids,
                                )
                            },
                            enabled = visibleSelectableUids.isNotEmpty(),
                        ) {
                            Text(stringResource(R.string.bulk_select_all))
                        }
                        TextButton(
                            onClick = { showBulkCategoryDialog = true },
                            enabled = selectedUids.isNotEmpty(),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_label),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.bulk_set_category))
                        }
                        TextButton(
                            onClick = { showBulkDeleteConfirm = true },
                            enabled = selectedUids.isNotEmpty(),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete_forever),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.bulk_delete),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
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

                item("skeleton") {
                    HistorySkeletonSlot(isEmpty = animatedList.value.isEmpty())
                }

                if (searchQuery.isNotBlank()) {
                    item("bill-search") {
                        TextButton(
                            onClick = {
                                appViewModel.openSheet(
                                    PathState(BILL_ITEM_SEARCH_SHEET, mapOf("initialQuery" to searchQuery)),
                                )
                            },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        ) {
                            Text(stringResource(R.string.search_bill_items_for, searchQuery))
                        }
                    }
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
                        showAccountNames = multiAccountEnabled,
                        readOnly = readOnly,
                        maskAmounts = blurAmounts,
                        selectionMode = selectionMode && !readOnly,
                        selectedUids = selectedUids,
                        onToggleSelect = { transaction ->
                            if (transaction.uid in selectableUids) {
                                selectedUids = BulkSelection.toggle(selectedUids, transaction.uid)
                            }
                        },
                        onEnterSelection = { transaction ->
                            if (!readOnly && transaction.uid in selectableUids) {
                                selectionMode = true
                                selectedUids = BulkSelection.toggle(selectedUids, transaction.uid)
                            }
                        },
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
                        onOpenBill = { transaction ->
                            appViewModel.openSheet(
                                PathState(
                                    BILL_BREAKDOWN_SHEET,
                                    mapOf("transactionUid" to transaction.uid),
                                )
                            )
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
                    // reverseLayout = true: the last item is the visual top of the list,
                    // so emit the configured top-to-bottom order reversed.
                    homeCards.visibleInOrder().asReversed().forEach { card ->
                        when (card) {
                            HomeCard.BUDGET -> item("budget-info") {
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

                            HomeCard.CAPTURE_REVIEW -> if (openCaptureCount > 0 || needsReviewCaptureCount > 0) {
                                item("capture-review-banner") {
                                    CaptureReviewBanner(
                                        count = if (needsReviewCaptureCount > 0) {
                                            needsReviewCaptureCount
                                        } else {
                                            openCaptureCount
                                        },
                                        needsReview = needsReviewCaptureCount > 0,
                                        onClick = {
                                            appViewModel.openSheet(
                                                PathState(
                                                    PENDING_CAPTURES_SHEET,
                                                    mapOf(
                                                        "filter" to if (needsReviewCaptureCount > 0) {
                                                            CaptureListFilter.NEEDS_REVIEW.name
                                                        } else {
                                                            CaptureListFilter.OPEN.name
                                                        },
                                                    ),
                                                ),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (!historyLoading && historyRows.isEmpty()) {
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
                        contentDescription = stringResource(R.string.history_scroll_to_bottom),
                        modifier = Modifier.size(ButtonDefaults.IconSize)
                    )

                }
            }
        }

        if (showBulkDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showBulkDeleteConfirm = false },
                title = { Text(stringResource(R.string.bulk_delete_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.bulk_delete_message,
                            selectedBulkTransactions.size,
                        )
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showBulkDeleteConfirm = false
                            val toRemove = selectedBulkTransactions
                            exitSelectionMode()
                            spendsViewModel.removeSpentBulk(toRemove)
                        }
                    ) {
                        Text(
                            text = stringResource(R.string.bulk_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showBulkDeleteConfirm = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }

        if (showBulkCategoryDialog) {
            val applyCategory: (String?) -> Unit = { category ->
                showBulkCategoryDialog = false
                val toUpdate = selectedBulkTransactions
                exitSelectionMode()
                spendsViewModel.setSpentCategoryBulk(toUpdate, category) { backfilled ->
                    if (category != null) {
                        appViewModel.showSnackbar(
                            context.getString(R.string.history_merchant_backfilled, backfilled),
                        )
                    }
                }
            }
            AlertDialog(
                onDismissRequest = { showBulkCategoryDialog = false },
                title = { Text(stringResource(R.string.bulk_set_category)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        TextButton(modifier = Modifier.fillMaxWidth(), onClick = { applyCategory(null) }) {
                            Text(stringResource(R.string.bulk_no_category), modifier = Modifier.fillMaxWidth())
                        }
                        allCategories.forEach { category ->
                            TextButton(modifier = Modifier.fillMaxWidth(), onClick = { applyCategory(category.name) }) {
                                val emoji = LocalCategoryOverrides.current[category.name]?.emoji
                                    ?: category.emoji
                                Text(
                                    if (emoji.isBlank()) {
                                        category.name
                                    } else {
                                        "$emoji ${category.name}"
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { showBulkCategoryDialog = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }
    }
}

@Composable
private fun CaptureReviewBanner(
    count: Int,
    needsReview: Boolean,
    onClick: () -> Unit,
) {
    val container = if (needsReview) {
        MaterialTheme.colorScheme.tertiaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val content = if (needsReview) {
        MaterialTheme.colorScheme.onTertiaryContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        color = container,
        contentColor = content,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_notifications),
                contentDescription = null,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = pluralStringResource(
                    R.plurals.history_capture_review_banner,
                    count,
                    count,
                ),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(R.drawable.ic_arrow_right),
                contentDescription = null,
            )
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
    dateFrom: LocalDate? = null,
    dateTo: LocalDate? = null,
    tagWords: String = "",
    includeArchived: Boolean = false,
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
        if (searching || onlyCategoryKey != null || includeArchived ||
            dateFrom != null || dateTo != null || tagWords.isNotBlank()
        ) {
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
        (!searching ||
            entry.comment.contains(searchQuery, ignoreCase = true) ||
            entry.transaction.category?.contains(searchQuery, ignoreCase = true) == true) &&
            (onlyDay == null || entry.day.isEqual(onlyDay)) &&
            (dateFrom == null || !entry.day.isBefore(dateFrom)) &&
            (dateTo == null || !entry.day.isAfter(dateTo)) &&
            matchesTagWords(entry, tagWords) &&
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
    dateFrom: LocalDate? = null,
    dateTo: LocalDate? = null,
    tagWords: String = "",
    includeArchived: Boolean = false,
    toDay: (Date) -> LocalDate = { it.toLocalDate() },
): List<RowEntity> {
    return composeHistoryRows(
        periodSpends = periodSpends,
        archivedTransactions = archivedTransactions,
        searchQuery = searchQuery,
        onlyDay = onlyDay,
        onlyCategoryKey = onlyCategoryKey,
        dateFrom = dateFrom,
        dateTo = dateTo,
        tagWords = tagWords,
        includeArchived = includeArchived,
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
    dateFrom: LocalDate? = null,
    dateTo: LocalDate? = null,
    tagWords: String = "",
    includeArchived: Boolean = false,
    toDay: (Date) -> LocalDate = { it.toLocalDate() },
): List<RowEntity> = withContext(dispatcher) {
    loadHistoryRowsSync(
        periodSpends = periodSpends,
        archivedTransactions = archivedTransactions,
        searchQuery = searchQuery,
        onlyDay = onlyDay,
        onlyCategoryKey = onlyCategoryKey,
        dateFrom = dateFrom,
        dateTo = dateTo,
        tagWords = tagWords,
        includeArchived = includeArchived,
        toDay = toDay,
    )
}

// Tag words are ANDed: every word must appear in the note or the stored category.
private val TAG_WORD_SEPARATOR = Regex("\\s+")

private fun matchesTagWords(entry: HistoryEntry, tagWords: String): Boolean {
    val words = tagWords.trim().split(TAG_WORD_SEPARATOR).filter { it.isNotBlank() }
    if (words.isEmpty()) return true
    val category = entry.transaction.category.orEmpty()
    return words.all { word ->
        entry.comment.contains(word, ignoreCase = true) || category.contains(word, ignoreCase = true)
    }
}

private data class HistoryEntry(
    val key: String,
    val date: Date,
    val day: LocalDate,
    val value: BigDecimal,
    val comment: String,
    val transaction: Transaction,
)
