package com.danilkinkin.buckwheat.history

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.DismissDirection
import androidx.compose.material.DismissState
import androidx.compose.material.ExperimentalMaterialApi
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

// History secondary-line label: plain account name, or "From → To" for transfers.
// Hidden entirely in single-account mode (multi-account toggle off).
private fun Transaction.accountLabel(
    accountNames: Map<Long, String>,
    showAccountNames: Boolean = true,
): String? {
    if (!showAccountNames) return null
    return if (type == TransactionType.TRANSFER) {
        val from = accountId?.let { accountNames[it] } ?: "?"
        val to = toAccountId?.let { accountNames[it] } ?: "?"
        "$from → $to"
    } else {
        accountId?.let { accountNames[it] }
    }
}

@OptIn(ExperimentalMaterialApi::class)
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
    onDelete: (Transaction) -> Unit = {},
    onCopy: (Transaction) -> Unit = {},
    onOpenBill: (Transaction) -> Unit = {},
    onSwipeEdit: (Transaction) -> Unit = {},
    onSwipeDelete: (Transaction) -> Unit = {},
    onTriedSwipe: () -> Unit = {},
    showTutorial: (Int) -> Boolean = { false },
) {
    val context = LocalContext.current
    val overrides = LocalCategoryOverrides.current

    Surface(
        modifier = modifier,
        shape = featureCardShape,
        color = DayCardContainerColor,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        ),
    ) {
        Column {
            DayCardHeader(day = day, dayTotal = dayTotal, currency = currency, maskAmount = maskAmounts)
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
                            stayDismissed = true,
                            onDismiss = { onSwipeDelete(transaction) },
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
                                onDelete = { onDelete(transaction) },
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
    Column(Modifier.padding(top = spacing.gutter)) {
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
                    text = stringResource(R.string.total_per_day),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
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

@OptIn(ExperimentalMaterialApi::class)
@Composable
private fun SwipeRowSheet(
    state: DismissState,
    content: @Composable () -> Unit,
) {
    val size = with(LocalDensity.current) {
        java.lang.Float.max(
            java.lang.Float.min(
                16.dp.toPx(),
                abs(state.offset.value),
            ), 0f
        ).toDp()
    }
    val animateCorners by remember {
        derivedStateOf {
            state.offset.value.absoluteValue > 30
        }
    }
    val startCorners by animateDpAsState(
        targetValue = when {
            state.dismissDirection == DismissDirection.StartToEnd &&
                    animateCorners -> 8.dp
            else -> 0.dp
        },
        animationSpec = motionSpec(spring()),
    )
    val endCorners by animateDpAsState(
        targetValue = when {
            state.dismissDirection == DismissDirection.EndToStart &&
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
