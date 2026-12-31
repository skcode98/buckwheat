package com.danilkinkin.buckwheat.history

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.ui.LocalCategoryOverrides
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import com.danilkinkin.buckwheat.util.numberFormat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

fun buildSpendCopyText(amount: String, comment: String): String =
    if (comment.isBlank()) amount else "$amount — $comment"

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SpentItemActions(
    transaction: Transaction,
    currency: ExtendCurrency,
    modifier: Modifier = Modifier,
    categoryEmojis: Map<String, String> = emptyMap(),
    accountName: String? = null,
    accountColor: androidx.compose.ui.graphics.Color? = null,
    maskAmount: Boolean = false,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onEnterSelection: (() -> Unit)? = null,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
    onRepeat: (() -> Unit)? = null,
    onOpenBill: (() -> Unit)? = null,
    onEditNote: (() -> Unit)? = null,
) {
    var actionsMenuExpanded by remember(transaction.uid) { mutableStateOf(false) }
    val hidden = maskAmount || NumberDisplayConfig.maskAmounts
    var peeking by remember(transaction.uid, transaction.value, hidden) { mutableStateOf(false) }
    val context = LocalContext.current
    if (peeking) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(lifecycle) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE) peeking = false
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
        LaunchedEffect(transaction.uid) {
            delay(10_000)
            peeking = false
        }
        AlertDialog(
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            onDismissRequest = { peeking = false },
            text = {
                Text(numberFormat(context, transaction.value, currency, exact = true, mask = false),
                    style = MaterialTheme.typography.headlineSmall)
            },
            confirmButton = {
                TextButton(onClick = { peeking = false }) { Text(stringResource(R.string.hide_now)) }
            },
        )
    }
    val overrides = LocalCategoryOverrides.current
    val category = remember(transaction, categoryEmojis, overrides) {
        categoryLabelFor(context, transaction, categoryEmojis, overrides)
    }

    Box(
        modifier
            .background(
                if (isSelected) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                } else {
                    MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                }
            )
            .combinedClickable(
                onClick = { if (selectionMode) onToggleSelect() else onEdit() },
                onLongClick = {
                    if (selectionMode) {
                        onToggleSelect()
                    } else if (onEnterSelection != null) {
                        onEnterSelection()
                    } else {
                        actionsMenuExpanded = true
                    }
                },
            )
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                )
            }
            TimelineRowContent(
                transaction = transaction,
                currency = currency,
                category = category,
                accountName = accountName,
                accountColor = accountColor,
                maskAmount = maskAmount,
                endPadding = 4.dp,
                modifier = Modifier.weight(1f),
            )
            if (!selectionMode) Box(modifier = Modifier.padding(end = 4.dp)) {
                androidx.compose.material3.IconButton(
                    onClick = { actionsMenuExpanded = true },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_more_vert),
                        contentDescription = stringResource(R.string.history_quick_edit),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TransactionMenu(
                    expanded = actionsMenuExpanded,
                    dismiss = { actionsMenuExpanded = false },
                    onEdit = onEdit,
                    onEditNote = onEditNote.takeIf { com.danilkinkin.buckwheat.ui.LocalTransactionNotesEnabled.current },
                    hasNote = com.danilkinkin.buckwheat.data.entities.SpendText.parse(transaction.comment,
                        transaction.note, com.danilkinkin.buckwheat.ui.LocalSplitSpendNotes.current).note.isNotBlank(),
                    onOpenBill = onOpenBill.takeIf { transaction.type == TransactionType.SPENT },
                    onDelete = onDelete,
                    onCopy = onCopy,
                    onRepeat = onRepeat.takeIf { !hidden && transaction.type == TransactionType.SPENT },
                    onPeek = if (hidden) ({ peeking = true }) else null,
                )
            }
        }
    }
}

@Composable
private fun TransactionMenu(
    expanded: Boolean,
    dismiss: () -> Unit,
    onEdit: () -> Unit,
    onOpenBill: (() -> Unit)?,
    onEditNote: (() -> Unit)?,
    hasNote: Boolean,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
    onRepeat: (() -> Unit)?,
    onPeek: (() -> Unit)?,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = dismiss,
        shape = MaterialTheme.shapes.large,
    ) {
        if (onPeek != null) DropdownMenuItem(
            text = { Text(stringResource(R.string.history_peek)) },
            onClick = { dismiss(); onPeek() },
            leadingIcon = { Icon(painterResource(R.drawable.ic_money), contentDescription = null) },
        )
        if (onRepeat != null) DropdownMenuItem(
            text = { Text(stringResource(R.string.history_repeat_draft)) },
            onClick = { dismiss(); onRepeat() },
            leadingIcon = { Icon(painterResource(R.drawable.ic_autorenew), contentDescription = null) },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.history_actions_edit)) },
            onClick = { dismiss(); onEdit() },
            leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
        )
        if (onOpenBill != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.bill_sheet_title)) },
                onClick = { dismiss(); onOpenBill() },
                leadingIcon = { Icon(painterResource(R.drawable.ic_receipt), contentDescription = null) },
            )
        }
        if (onEditNote != null) DropdownMenuItem(
            text = { Text(stringResource(if (hasNote) R.string.transaction_edit_note else R.string.transaction_add_note)) },
            onClick = { dismiss(); onEditNote() },
            leadingIcon = { Icon(painterResource(R.drawable.ic_comment), contentDescription = null) },
        )
        if (onPeek == null) DropdownMenuItem(
            text = { Text(stringResource(R.string.history_actions_copy)) },
            onClick = { dismiss(); onCopy() },
            leadingIcon = { Icon(painterResource(R.drawable.ic_content_copy), null) },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.history_actions_delete), color = MaterialTheme.colorScheme.error) },
            onClick = { dismiss(); onDelete() },
            leadingIcon = { Icon(painterResource(R.drawable.ic_delete_forever), null, tint = MaterialTheme.colorScheme.error) },
        )
    }
}
