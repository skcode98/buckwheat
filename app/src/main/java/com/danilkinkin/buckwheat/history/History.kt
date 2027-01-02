package com.danilkinkin.buckwheat.history

import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.analytics.WholeBudgetCard
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.billbreakdown.ui.BILL_BREAKDOWN_SHEET
import com.danilkinkin.buckwheat.billbreakdown.ui.BILL_ITEM_SEARCH_SHEET
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.transactionMatchesCategory
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.data.entities.archivedWithoutActiveCopies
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
    readOnly: Boolean = false,
    onClose: () -> Unit = {},
    searchQuery: String = "",
    onlyDay: LocalDate? = null,
    onlyCategoryKey: CategoryKey? = null,
    showAllPeriods: Boolean = false,
    budgetOnly: Boolean = false,
    amountMin: BigDecimal? = null,
    amountMax: BigDecimal? = null,
    dateFrom: LocalDate? = null,
    dateTo: LocalDate? = null,
    tagWords: String = "",
    topAligned: Boolean = false,
    emptyContent: (@Composable () -> Unit)? = null,
) {
    val scrollState = rememberLazyListState()
    if (topAligned) {
        LaunchedEffect(searchQuery, amountMin, amountMax, onlyCategoryKey, dateFrom, dateTo, tagWords) {
            scrollState.scrollToItem(0)
        }
    }
    val coroutineScope = rememberCoroutineScope()

    val context = LocalContext.current
    val splitNotes = com.danilkinkin.buckwheat.ui.LocalSplitSpendNotes.current
    val notesEnabled = com.danilkinkin.buckwheat.ui.LocalTransactionNotesEnabled.current
    val clipboard = LocalClipboardManager.current

    // Home card layout (Settings > Preferences > Home & analytics cards). Defaults keep
    // today's set and order, so nothing changes until the user edits it.
    val settingsRepository = remember { SettingsRepository(context) }
    val homeCards by remember { settingsRepository.getHomeCardsLayout() }
        .collectAsStateWithLifecycle(initialValue = CardLayout.defaultLayout(HOME_CARD_DEFAULT_ORDER))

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
    val periodSpends by (if (budgetOnly) spendsViewModel.periodBudgetSpends else spendsViewModel.periodSpends)
        .collectAsStateWithLifecycle()
    val archivedTransactions by spendsViewModel.archivedTransactions.collectAsStateWithLifecycle()
    val accounts by spendsViewModel.accounts.collectAsStateWithLifecycle()
    val allAccounts by spendsViewModel.allAccounts.collectAsStateWithLifecycle()
    val multiAccountEnabled by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()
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
    var showBulkEditDialog by remember { mutableStateOf(false) }
    var bulkNotePrefix by remember { mutableStateOf("") }
    var bulkAccountId by remember { mutableStateOf<Long?>(null) }
    val selectableUids = remember(sourceSpends) { sourceSpends.map { it.uid }.toSet() }
    val editableSpends = remember(sourceSpends) { sourceSpends.associateBy { it.uid } }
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
    // One atomic producer state: loading(empty) -> populated(list) | empty(no loading).
    val historyState by produceState(
        initialValue = HistoryRowsState(),
        sourceSpends,
        filteredArchivedTransactions,
        searchQuery,
        notesEnabled,
        onlyDay,
        onlyCategoryKey,
        amountMin,
        amountMax,
        dateFrom,
        dateTo,
        tagWords,
    ) {
        value = HistoryRowsState(rows = value.rows, loading = true)
        val rows = withContext(Dispatchers.IO) {
            loadHistoryRowsSync(
                periodSpends = sourceSpends,
                archivedTransactions = if (budgetOnly) emptyList() else filteredArchivedTransactions,
                searchQuery = searchQuery,
                searchNotes = notesEnabled,
                onlyDay = onlyDay,
                onlyCategoryKey = onlyCategoryKey,
                dateFrom = dateFrom,
                dateTo = dateTo,
                tagWords = tagWords,
                includeArchived = amountMin != null || amountMax != null ||
                    dateFrom != null || dateTo != null || tagWords.isNotBlank(),
            )
        }
        value = HistoryRowsState(rows = rows, loading = false)
    }
    val historyRows = historyState.rows
    val historyLoading = historyState.loading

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
                            fontWeight = FontWeight.SemiBold,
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
                            onClick = { showBulkEditDialog = true },
                            enabled = selectedUids.isNotEmpty() && !readOnly,
                        ) {
                            Text(stringResource(R.string.tools_bulk_apply))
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
                reverseLayout = !topAligned,
                state = scrollState
            ) {

                if (topAligned && searchQuery.isNotBlank()) {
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

                if (!topAligned) item("spacer-2") {
                    Spacer(modifier = Modifier.height(2.dp))
                }

                if (!topAligned) item("end-checker") {
                    DisposableEffect(Unit) {
                        appViewModel.lockSwipeable.value = false

                        onDispose {
                            appViewModel.lockSwipeable.value = true
                        }
                    }
                }

                if (!topAligned) item("spacer") {
                    Spacer(modifier = Modifier.height(18.dp))
                }

                item("skeleton") {
                    HistorySkeletonSlot(
                        isEmpty = historyRows.isEmpty(),
                        loading = historyLoading,
                    )
                }

                animatedItemsIndexed(
                    state = animatedList.value,
                ) { _, row ->
                    DayCard(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        day = row.day,
                        transactions = row.transactions,
                        dayTotal = row.dayTotal ?: BigDecimal.ZERO,
                        firstTransactionIndex = row.firstTransactionIndex,
                        currency = currency.value,
                        categoryEmojis = categoryEmojis,
                        accountNames = accountNames,
                        showAccountNames = multiAccountEnabled,
                        readOnly = readOnly,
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
                            editorViewModel.startEditingSpent(transaction, splitNotes)
                            onClose()
                        },
                        noteEditable = { transaction -> editableSpends[transaction.uid] === transaction },
                        onEditNote = { transaction ->
                            editorViewModel.startEditingSpent(transaction, splitNotes, editNote = true)
                            onClose()
                        },
                        onRepeat = { transaction ->
                            val accountId = transaction.accountId
                            val validAccount = accountId == null || accounts.any { it.id == accountId && !it.archived }
                            val defaultId = com.danilkinkin.buckwheat.accounts.AccountBalances.defaultAccountId(accounts)
                            if (!validAccount || (!multiAccountEnabled && accountId != null && accountId != defaultId)) {
                                appViewModel.showSnackbar(context.getString(R.string.repeat_account_unavailable))
                            } else if (editorViewModel.repeatExpense(transaction, splitNotes)) {
                                onClose()
                            } else {
                                appViewModel.showSnackbar(context.getString(R.string.repeat_busy))
                            }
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
                            editorViewModel.startEditingSpent(transaction, splitNotes)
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

                if (!readOnly && homeCards.isVisible(HomeCard.BUDGET)) {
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
        }

        if (!historyLoading && historyRows.isEmpty()) {
            val searching = searchQuery.isNotBlank() || onlyCategoryKey != null ||
                amountMin != null || amountMax != null || dateFrom != null ||
                dateTo != null || tagWords.isNotBlank() || onlyDay != null
            if (searching) {
                Box(
                    Modifier.fillMaxSize().padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        icon = painterResource(R.drawable.ic_search),
                        headline = if (searchQuery.isNotBlank()) {
                            stringResource(R.string.search_no_results_for, searchQuery)
                        } else {
                            stringResource(R.string.search_no_results_headline)
                        },
                        description = stringResource(R.string.search_no_results_desc),
                    )
                }
            } else if (emptyContent != null) {
                emptyContent()
            } else {
                NoSpends()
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
                        .padding(end = 16.dp, bottom = 16.dp)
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
                title = { Text(stringResource(R.string.bulk_delete_title), style = MaterialTheme.typography.titleLarge) },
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
                title = { Text(stringResource(R.string.bulk_set_category), style = MaterialTheme.typography.titleLarge) },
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

        if (showBulkEditDialog) {
            AlertDialog(
                onDismissRequest = { showBulkEditDialog = false },
                title = { Text(stringResource(R.string.tools_bulk_apply), style = MaterialTheme.typography.titleLarge) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.tools_bulk_drag_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(
                            value = bulkNotePrefix,
                            onValueChange = { bulkNotePrefix = it },
                            label = { Text(stringResource(R.string.tools_bulk_edit_note)) },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                        )
                        if (allAccounts.size > 1) {
                            Text(stringResource(R.string.tools_bulk_edit_category),
                                style = MaterialTheme.typography.labelLarge)
                            val options = listOf<Long?>(null) + allAccounts.map { it.id }
                            Row(Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (option in options) {
                                    val name = allAccounts.firstOrNull { it.id == option }?.name
                                        ?: stringResource(R.string.bulk_no_category)
                                    val selected = bulkAccountId == option
                                    TextButton(onClick = { bulkAccountId = option }) {
                                        Text(if (selected) "[$name]" else name)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = bulkNotePrefix.isNotBlank() || bulkAccountId != null,
                        onClick = {
                            val toUpdate = selectedBulkTransactions
                            val prefix = bulkNotePrefix
                            val targetAccount = bulkAccountId
                            showBulkEditDialog = false
                            bulkNotePrefix = ""
                            bulkAccountId = null
                            exitSelectionMode()
                            for (tx in toUpdate) {
                                val edited = tx.copy(
                                    comment = if (prefix.isNotBlank()) "$prefix${tx.comment}" else tx.comment,
                                    accountId = targetAccount ?: tx.accountId,
                                )
                                if (edited != tx) spendsViewModel.editSpent(tx, edited, learnMerchant = false)
                            }
                        },
                    ) { Text(stringResource(R.string.tools_bulk_apply)) }
                },
                dismissButton = {
                    TextButton(onClick = { showBulkEditDialog = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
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
    searchNotes: Boolean = true,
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
            // Drop archived copies that already appear as active rows (multiset dedupe:
            // matching type/value/date/comment/note/accounts/marker). Genuine duplicates
            // keep their surplus copies, so category drilldown never double-counts.
            val archivedOnly = archivedWithoutActiveCopies(
                periodSpends,
                archivedTransactions.map { it.toTransaction() },
            )
            archivedOnly.forEach { transaction ->
                if (transaction.type != TransactionType.SPENT) return@forEach
                add(
                    HistoryEntry(
                        "spent-archived-${transaction.uid}",
                        transaction.date,
                        toDay(transaction.date),
                        transaction.value,
                        transaction.comment,
                        transaction,
                    )
                )
            }
        }
    }.filter { entry ->
        (!searching ||
            entry.comment.contains(searchQuery, ignoreCase = true) ||
            (searchNotes && entry.transaction.note?.contains(searchQuery, ignoreCase = true) == true) ||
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
    searchNotes: Boolean = true,
    toDay: (Date) -> LocalDate = { it.toLocalDate() },
): List<RowEntity> {
    return composeHistoryRows(
        searchNotes = searchNotes,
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

private data class HistoryRowsState(
    val rows: List<RowEntity> = emptyList(),
    val loading: Boolean = true,
)
