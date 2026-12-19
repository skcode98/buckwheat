package com.danilkinkin.buckwheat.billbreakdown.ui

import android.app.DatePickerDialog
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.billbreakdown.BillHistoryViewModel
import com.danilkinkin.buckwheat.billbreakdown.data.BillItemRow
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.categories.categoryKeyForName
import com.danilkinkin.buckwheat.editor.EditorViewModel
import com.danilkinkin.buckwheat.history.TimelineRail
import com.danilkinkin.buckwheat.history.timelinePaletteFor
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

const val BILL_ITEM_SEARCH_SHEET = "billItemSearch"

// Item history and search over saved bill items. Read-only: never touches
// expense amounts, only opens the parent expense in the editor.
@Composable
fun BillItemSearchSheet(
    onClose: () -> Unit,
    onOpenAnalytics: (() -> Unit)? = null,
    initialQuery: String? = null,
    initialMerchant: String? = null,
    initialCategory: String? = null,
    viewModel: BillHistoryViewModel = hiltViewModel(),
    editorViewModel: EditorViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val topPadding = LocalBottomSheetScrollState.current.topPadding
    val filters by viewModel.filters.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val merchants by viewModel.merchants.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val openedParent by viewModel.openedParent.collectAsStateWithLifecycle()
    val parentMissing by viewModel.parentMissing.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var detail by remember { mutableStateOf<BillItemRow?>(null) }
    var showClearReceipts by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.applyInitialArgs(initialQuery, initialMerchant, initialCategory)
    }
    LaunchedEffect(openedParent) {
        openedParent?.let { parent ->
            viewModel.consumeOpenedParent()
            editorViewModel.startEditingSpent(parent)
            onClose()
        }
    }
    LaunchedEffect(listState, items) {
        snapshotFlow {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= listState.layoutInfo.totalItemsCount - 5
        }
            .collect { nearEnd -> if (nearEnd) viewModel.loadMore() }
    }

    Column(Modifier.fillMaxSize().padding(top = topPadding)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.bill_items_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            if (onOpenAnalytics != null) {
                IconButton(onClick = onOpenAnalytics) {
                    Icon(
                        painterResource(R.drawable.ic_bill_analytics),
                        contentDescription = stringResource(R.string.bill_analytics_title),
                    )
                }
            }
            IconButton(onClick = { showClearReceipts = true }) {
                Icon(
                    painterResource(R.drawable.ic_delete_forever),
                    contentDescription = stringResource(R.string.bill_clear_receipts),
                )
            }
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.bill_close))
            }
        }
        if (showClearReceipts) {
            AlertDialog(
                onDismissRequest = { showClearReceipts = false },
                title = { Text(stringResource(R.string.bill_clear_receipts_title)) },
                text = { Text(stringResource(R.string.bill_clear_receipts_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showClearReceipts = false
                            viewModel.clearReceipts()
                        },
                    ) {
                        Text(stringResource(R.string.delete))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearReceipts = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }

        OutlinedTextField(
            value = filters.query,
            onValueChange = viewModel::setQuery,
            singleLine = true,
            placeholder = { Text(stringResource(R.string.bill_items_search_hint)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MerchantFilterChip(
                merchants = merchants,
                selected = filters.merchant,
                onSelect = viewModel::setMerchant,
            )
            DateFilterChip(
                label = stringResource(R.string.bill_items_from),
                value = filters.start,
                context = context,
                onPick = { viewModel.setDateRange(it, filters.end) },
                onClear = { viewModel.setDateRange(null, filters.end) },
            )
            DateFilterChip(
                label = stringResource(R.string.bill_items_to),
                value = filters.end,
                context = context,
                onPick = { viewModel.setDateRange(filters.start, it) },
                onClear = { viewModel.setDateRange(filters.start, null) },
            )
            FilterChip(
                selected = filters.verifiedOnly,
                onClick = { viewModel.setVerifiedOnly(!filters.verifiedOnly) },
                label = { Text(stringResource(R.string.bill_items_verified_only)) },
            )
        }

        if (categories.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                categories.forEach { category ->
                    FilterChip(
                        selected = category in filters.categories,
                        onClick = { viewModel.toggleCategory(category) },
                        label = { Text(category) },
                    )
                }
            }
        }

        val hasFilter = filters.query.isNotBlank() || filters.merchant.isNotBlank() ||
            filters.start != null || filters.end != null ||
            filters.categories.isNotEmpty() || filters.verifiedOnly
        if (hasFilter) {
            TextButton(onClick = viewModel::clearFilters) {
                Text(stringResource(R.string.bill_items_clear_filters))
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (items.isEmpty()) {
            EmptyState(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                icon = painterResource(R.drawable.ic_receipt),
                description = stringResource(
                    if (hasFilter) R.string.bill_items_empty_filtered else R.string.bill_items_empty,
                ),
            )
        } else {
            val grouped = remember(items) {
                items.groupBy { it.billDate.dayStart() }
                    .toSortedMap(compareByDescending<Long> { it })
            }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                grouped.forEach { (day, rows) ->
                    item(key = "day-$day") {
                        Text(
                            text = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(day)),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                    itemsIndexed(rows, key = { _, it -> "row-${it.item.id}" }) { index, row ->
                        val key = remember(row) { categoryKeyForName(row.item.category) }
                        Row(Modifier.fillMaxWidth()) {
                            TimelineRail(
                                palette = timelinePaletteFor(key),
                                emoji = categoryEmoji(key),
                                isLast = index == rows.lastIndex,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                            BillItemResultRow(
                                row = row,
                                onClick = { detail = row },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    detail?.let { row ->
        BillItemDetailDialog(
            row = row,
            receipt = viewModel.receiptFile(row.receiptImagePath),
            parentMissing = parentMissing,
            onOpenExpense = { viewModel.openParent(row.parentTransactionId) },
            onClose = {
                viewModel.consumeParentMissing()
                detail = null
            },
        )
    }
}

@Composable
private fun MerchantFilterChip(
    merchants: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { expanded = true },
            label = {
                Text(selected.ifBlank { stringResource(R.string.bill_items_all_merchants) })
            },
            trailingIcon = { Icon(painterResource(R.drawable.ic_arrow_down), contentDescription = null) },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.bill_items_all_merchants)) },
                onClick = {
                    expanded = false
                    if (selected.isNotBlank()) onSelect(selected)
                },
            )
            merchants.forEach { merchant ->
                DropdownMenuItem(
                    text = { Text(merchant) },
                    onClick = {
                        expanded = false
                        if (merchant != selected) onSelect(merchant)
                    },
                )
            }
        }
    }
}

@Composable
private fun DateFilterChip(
    label: String,
    value: Date?,
    context: Context,
    onPick: (Date) -> Unit,
    onClear: () -> Unit,
) {
    AssistChip(
        onClick = { showDatePicker(context, value, onPick) },
        label = {
            Text(
                if (value == null) {
                    label
                } else {
                    "$label: ${DateFormat.getDateInstance(DateFormat.SHORT).format(value)}"
                },
            )
        },
        trailingIcon = if (value == null) {
            null
        } else {
            {
                IconButton(onClick = onClear, modifier = Modifier.size(20.dp)) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = null, modifier = Modifier.size(14.dp))
                }
            }
        },
    )
}

private fun categoryEmoji(key: CategoryKey): String = when (key) {
    is CategoryKey.BuiltIn -> key.category.emoji
    is CategoryKey.Custom -> SpendCategory.emojiFor(key.name, null)
}

@Composable
private fun BillItemResultRow(row: BillItemRow, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = row.item.itemName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = listOfNotNull(
                row.merchantName?.takeIf { it.isNotBlank() },
                row.item.category,
            ).joinToString(" · ")
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (row.receiptImagePath != null) {
            Icon(
                painter = painterResource(R.drawable.ic_receipt),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = row.item.lineTotal.money(),
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

@Composable
private fun BillItemDetailDialog(
    row: BillItemRow,
    receipt: File?,
    parentMissing: Boolean,
    onOpenExpense: () -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(row.item.itemName) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DetailLine(
                    stringResource(R.string.bill_items_details_quantity),
                    row.item.quantity.stripTrailingZeros().toPlainString(),
                )
                DetailLine(stringResource(R.string.bill_unit_price), row.item.unitPrice.money())
                DetailLine(stringResource(R.string.bill_line_total), row.item.lineTotal.money())
                row.item.category?.let { DetailLine(stringResource(R.string.bill_category), it) }
                row.merchantName?.takeIf { it.isNotBlank() }
                    ?.let { DetailLine(stringResource(R.string.bill_merchant), it) }
                DetailLine(
                    stringResource(R.string.bill_date),
                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(row.billDate),
                )
                DetailLine(
                    stringResource(R.string.bill_sheet_title),
                    stringResource(
                        when (row.verificationStatus) {
                            "VERIFIED" -> R.string.bill_verified_badge
                            "NEEDS_REVIEW" -> R.string.bill_needs_review_badge
                            else -> R.string.bill_unverified_badge
                        },
                    ),
                )
                receipt?.let { file ->
                    val bitmap = remember(file) {
                        BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                    }
                    DisposableEffect(bitmap) {
                        onDispose { bitmap?.asAndroidBitmap()?.recycle() }
                    }
                    bitmap?.let {
                        androidx.compose.foundation.Image(
                            bitmap = it,
                            contentDescription = stringResource(R.string.bill_preview_receipt),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp)
                                .padding(top = 8.dp),
                        )
                    }
                }
                if (parentMissing) {
                    Text(
                        text = stringResource(R.string.bill_items_parent_missing),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onOpenExpense, enabled = !parentMissing) {
                Text(stringResource(R.string.bill_open_expense))
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) {
                Text(stringResource(R.string.bill_close))
            }
        },
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(text = value, style = MaterialTheme.typography.bodySmall)
    }
}

private fun showDatePicker(context: Context, initial: Date?, onPicked: (Date) -> Unit) {
    val calendar = Calendar.getInstance().apply { initial?.let { time = it } }
    DatePickerDialog(
        context,
        { _, year, month, day ->
            onPicked(
                Calendar.getInstance().apply {
                    set(year, month, day, 0, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }.time,
            )
        },
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH),
        calendar.get(Calendar.DAY_OF_MONTH),
    ).show()
}

private fun Date.dayStart(): Long = Calendar.getInstance().apply {
    time = this@dayStart
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun BigDecimal.money(): String = setScale(2, RoundingMode.HALF_UP).toPlainString()
