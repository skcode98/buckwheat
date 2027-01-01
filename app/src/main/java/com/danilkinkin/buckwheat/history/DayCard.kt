package com.danilkinkin.buckwheat.history

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import com.danilkinkin.buckwheat.tools.nextDragSelection
import com.danilkinkin.buckwheat.tools.rowIndexAt
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.ui.LocalCategoryOverrides
import com.danilkinkin.buckwheat.ui.motionSpec
import com.danilkinkin.buckwheat.util.isToday
import com.danilkinkin.buckwheat.util.maskAmountText
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.prettyDate
import com.danilkinkin.buckwheat.util.toDate
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import kotlin.math.abs
import kotlin.math.absoluteValue

val DayCardContainerColor: Color
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.surfaceContainerLow

// History secondary-line label: plain account name, or "From â†’ To" for transfers.
// Hidden entirely in single-account mode (multi-account toggle off).
private fun Transaction.accountLabel(
    accountNames: Map<Long, String>,
    showAccountNames: Boolean = true,
): String? {
    if (!showAccountNames) return null
    return if (type == TransactionType.TRANSFER) {
        val from = accountId?.let { accountNames[it] } ?: "?"
        val to = toAccountId?.let { accountNames[it] } ?: "?"
        "$from â†’ $to"
    } else {
        accountId?.let { accountNames[it] }
    }
}

@Composable
fun DayCard(
    day: LocalDate,
    transactions: List<Transaction>,
    dayTotal: BigDecimal,
    firstTransactionIndex: Int,
    modifier: Modifier = Modifier,
    currency: ExtendCurrency,
    categoryEmojis: Map<String, String> = emptyMap(),
    accountNames: Map<Long, String> = emptyMap(),
    showAccountNames: Boolean = true,
    readOnly: Boolean = false,
    maskAmounts: Boolean = false,
    selectionMode: Boolean = false,
    selectedUids: Set<Int> = emptySet(),
    onToggleSelect: (Transaction) -> Unit = {},
    onEnterSelection: (Transaction) -> Unit = {},
    onEdit: (Transaction) -> Unit = {},
    onRepeat: ((Transaction) -> Unit)? = null,
    onDelete: (Transaction) -> Unit = {},
    onCopy: (Transaction) -> Unit = {},
    onOpenBill: (Transaction) -> Unit = {},
    onSwipeEdit: (Transaction) -> Unit = {},
    onSwipeDelete: (Transaction) -> Unit = {},
    onTriedSwipe: () -> Unit = {},
    showTutorial: (Int) -> Boolean = { false },
    noteEditable: (Transaction) -> Boolean = { false },
    onEditNote: (Transaction) -> Unit = {},
) {
    val context = LocalContext.current
    val overrides = LocalCategoryOverrides.current
    var collapsed by rememberSaveable(day.toEpochDay()) { mutableStateOf(false) }
    var pendingDelete by remember(day, selectionMode, readOnly) {
        mutableStateOf<Pair<Transaction, Boolean>?>(null)
    }
    pendingDelete?.takeIf { it.first in transactions }?.let { (target, swiped) ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.history_confirm_swipe), style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(numberFormat(context, target.value, currency)
                    .let { if (maskAmounts) maskAmountText(it) else it })
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    if (swiped) onSwipeDelete(target) else onDelete(target)
                }) { Text(stringResource(R.string.history_swipe_remove), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    Surface(
        modifier = modifier,
        shape = featureCardShape,
        color = DayCardContainerColor,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        ),
    ) {
        val dragRowBounds = remember { mutableStateMapOf<Int, ClosedRange<Float>>() }
        val dragVisited = remember { mutableStateOf(setOf<Int>()) }
        val selectableOrder = remember(transactions, selectionMode) {
            transactions.filter { it.type != TransactionType.TRANSFER }.map { it.uid }
        }
        val toggleSelect = rememberUpdatedState(onToggleSelect)
        val dragTransactions = rememberUpdatedState(transactions)
        Column(
            Modifier.then(
                if (selectionMode) Modifier.pointerInput(dragRowBounds.size, selectableOrder) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { offset ->
                            dragVisited.value = emptySet()
                            val bounds = selectableOrder.map { uid ->
                                dragRowBounds[uid]?.let { it.start to it.endInclusive } ?: (0f to 0f)
                            }
                            val idx = rowIndexAt(bounds, offset.y)
                            if (idx != null) {
                                val uid = selectableOrder[idx]
                                val (next, added) = nextDragSelection(dragVisited.value, uid)
                                dragVisited.value = next
                                if (added) dragTransactions.value.firstOrNull { it.uid == uid }?.let(toggleSelect.value)
                            }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val bounds = selectableOrder.map { uid ->
                                dragRowBounds[uid]?.let { it.start to it.endInclusive } ?: (0f to 0f)
                            }
                            val idx = rowIndexAt(bounds, change.position.y)
                            if (idx != null) {
                                val uid = selectableOrder[idx]
                                val (next, added) = nextDragSelection(dragVisited.value, uid)
                                dragVisited.value = next
                                if (added) dragTransactions.value.firstOrNull { it.uid == uid }?.let(toggleSelect.value)
                            }
                        },
                    )
                } else Modifier,
            ),
        ) {
            DayCardHeader(day = day, dayTotal = dayTotal, currency = currency, maskAmount = maskAmounts,
                count = transactions.size, collapsed = collapsed && !selectionMode,
                onToggle = if (selectionMode) null else ({ collapsed = !collapsed }))
            if (collapsed && !selectionMode) return@Column
            transactions.forEachIndexed { index, transaction ->
                val category = remember(transaction, categoryEmojis, overrides) {
                    categoryLabelFor(context, transaction, categoryEmojis, overrides)
                }

                // Transfers render read-only: editing/deleting them through the spend
                // editor would corrupt account balances and budget counters.
                if (readOnly || transaction.type == TransactionType.TRANSFER) {
                    TimelineRowContent(
                        transaction = transaction,
                        currency = currency,
                        category = category,
                        accountName = transaction.accountLabel(accountNames, showAccountNames),
                        maskAmount = maskAmounts,
                        accountColor = if (showAccountNames) {
                            com.danilkinkin.buckwheat.accounts.AccountColors.colorForId(
                                transaction.accountId,
                            )
                        } else {
                            null
                        },
                    )
                } else if (selectionMode) {
                    SpentItemActions(
                        transaction = transaction,
                        modifier = Modifier.onGloballyPositioned { coords ->
                            val top = coords.positionInParent().y
                            dragRowBounds[transaction.uid] = top..(top + coords.size.height)
                        },
                        currency = currency,
                        categoryEmojis = categoryEmojis,
                        accountName = transaction.accountLabel(accountNames, showAccountNames),
                        accountColor = if (showAccountNames) {
                            com.danilkinkin.buckwheat.accounts.AccountColors.colorForId(
                                transaction.accountId,
                            )
                        } else {
                            null
                        },
                        selectionMode = true,
                        isSelected = transaction.uid in selectedUids,
                        maskAmount = maskAmounts,
                        onToggleSelect = { onToggleSelect(transaction) },
                        onEnterSelection = { onEnterSelection(transaction) },
                        onEdit = { onEdit(transaction) },
                        onDelete = { onDelete(transaction) },
                        onCopy = { onCopy(transaction) },
                        onOpenBill = { onOpenBill(transaction) },
                    )
                } else {
                    SwipeActions(
                        startActionsConfig = SwipeActionsConfig(
                            threshold = 0.4f,
                            background = MaterialTheme.colorScheme.tertiaryContainer,
                            backgroundActive = MaterialTheme.colorScheme.tertiary,
                            iconTint = MaterialTheme.colorScheme.onTertiary,
                            icon = painterResource(R.drawable.ic_edit),
                            stayDismissed = false,
                            onDismiss = { onSwipeEdit(transaction) },
                        ),
                        endActionsConfig = SwipeActionsConfig(
                            threshold = 0.4f,
                            background = MaterialTheme.colorScheme.errorContainer,
                            backgroundActive = MaterialTheme.colorScheme.error,
                            iconTint = MaterialTheme.colorScheme.onError,
                            icon = painterResource(R.drawable.ic_delete_forever),
                            stayDismissed = false,
                            onDismiss = { pendingDelete = transaction to true },
                        ),
                        onTried = onTriedSwipe,
                        showTutorial = showTutorial(firstTransactionIndex + index),
                    ) { state ->
                        SwipeRowSheet(state = state) {
                            SpentItemActions(
                                transaction = transaction,
                                currency = currency,
                                categoryEmojis = categoryEmojis,
                                accountName = transaction.accountLabel(accountNames, showAccountNames),
                                accountColor = if (showAccountNames) {
                                    com.danilkinkin.buckwheat.accounts.AccountColors.colorForId(
                                        transaction.accountId,
                                    )
                                } else {
                                    null
                                },
                                maskAmount = maskAmounts,
                                onEnterSelection = { onEnterSelection(transaction) },
                                onEdit = { onEdit(transaction) },
                                onRepeat = onRepeat?.let { repeat -> { repeat(transaction) } },
                                onEditNote = if (noteEditable(transaction)) ({ onEditNote(transaction) }) else null,
                                onDelete = { pendingDelete = transaction to false },
                                onCopy = { onCopy(transaction) },
                                onOpenBill = { onOpenBill(transaction) },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun DayCardHeader(
    day: LocalDate,
    dayTotal: BigDecimal,
    currency: ExtendCurrency,
    maskAmount: Boolean = false,
    count: Int,
    collapsed: Boolean,
    onToggle: (() -> Unit)?,
) {
    val context = LocalContext.current
    val label = if (isToday(day.toDate())) {
        stringResource(R.string.today)
    } else {
        val locale = LocalConfiguration.current.locales[0]
        val weekday = DateTimeFormatter.ofPattern("EEE", locale).format(day)
        val datePart = prettyDate(day.toDate(), forceShowDate = true, showTime = false)
        "$weekday, $datePart"
    }

    val spacing = LocalAppearance.current.spacing
    Column(Modifier.then(if (onToggle != null) Modifier.clickable(onClick = onToggle) else Modifier)
        .padding(top = spacing.gutter)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.gutter, end = spacing.gutter, bottom = spacing.rowPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Spacer(Modifier.width(8.dp))
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.End,
            ) {
                Text(
                    text = if (onToggle == null) stringResource(R.string.total_per_day)
                        else context.resources.getQuantityString(R.plurals.history_group_toggle, count, count,
                            stringResource(if (collapsed) R.string.settings_collapsed else R.string.settings_expanded)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = numberFormat(context, dayTotal, currency = currency)
                        .let { if (maskAmount) maskAmountText(it) else it },
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = spacing.gutter),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
    }
}

@Composable
private fun SwipeRowSheet(
    state: SwipeToDismissBoxState,
    content: @Composable () -> Unit,
) {
    val offset = runCatching { state.requireOffset() }.getOrDefault(0f)
    val size = with(LocalDensity.current) {
        java.lang.Float.max(
            java.lang.Float.min(
                16.dp.toPx(),
                abs(offset),
            ), 0f
        ).toDp()
    }
    val animateCorners by remember(offset) {
        derivedStateOf {
            offset.absoluteValue > 30
        }
    }
    val startCorners by animateDpAsState(
        targetValue = when {
            state.dismissDirection == SwipeToDismissBoxValue.StartToEnd &&
                    animateCorners -> 8.dp
            else -> 0.dp
        },
        animationSpec = motionSpec(spring()),
    )
    val endCorners by animateDpAsState(
        targetValue = when {
            state.dismissDirection == SwipeToDismissBoxValue.EndToStart &&
                    animateCorners -> 8.dp
            else -> 0.dp
        },
        animationSpec = motionSpec(spring()),
    )

    Box(Modifier.height(IntrinsicSize.Min)) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = min(size / 4f, 4.dp))
                .clip(RoundedCornerShape(size)),
            color = DayCardContainerColor,
            shape = RoundedCornerShape(
                topStart = startCorners,
                bottomStart = startCorners,
                topEnd = endCorners,
                bottomEnd = endCorners,
            ),
        ) {
        }
        Box(Modifier.padding(vertical = 4.dp)) {
            content()
        }
    }
}

@Preview(name = "Day card", widthDp = 360)
@Composable
private fun PreviewDayCard() {
    BuckwheatTheme {
        DayCard(
            day = LocalDate.now().minusDays(1),
            transactions = listOf(
                Transaction(
                    type = TransactionType.SPENT,
                    value = BigDecimal("1240"),
                    date = Date(System.currentTimeMillis() - 3 * 3600 * 1000),
                    comment = "Lunch at a cafe",
                ),
                Transaction(
                    type = TransactionType.SPENT,
                    value = BigDecimal("380"),
                    date = Date(System.currentTimeMillis() - 10 * 3600 * 1000),
                    comment = "Bus ticket",
                ),
            ),
            dayTotal = BigDecimal("1620"),
            firstTransactionIndex = 0,
            currency = ExtendCurrency.none(),
            readOnly = true,
        )
    }
}
