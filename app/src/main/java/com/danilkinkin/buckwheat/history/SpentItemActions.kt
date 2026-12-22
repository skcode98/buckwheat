package com.danilkinkin.buckwheat.history

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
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
    onOpenBill: (() -> Unit)? = null,
) {
    var actionsMenuExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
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
                modifier = Modifier.weight(1f),
            )
        }
        if (!selectionMode && onEnterSelection == null) {
            DropdownMenu(
                expanded = actionsMenuExpanded,
                onDismissRequest = { actionsMenuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.history_actions_edit)) },
                    onClick = {
                        actionsMenuExpanded = false
                        onEdit()
                    },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_edit),
                            contentDescription = null,
                        )
                    },
                )
                if (onOpenBill != null && transaction.type == TransactionType.SPENT) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bill_sheet_title)) },
                        onClick = {
                            actionsMenuExpanded = false
                            onOpenBill()
                        },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_receipt),
                                contentDescription = null,
                            )
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.history_actions_delete), color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        actionsMenuExpanded = false
                        onDelete()
                    },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete_forever),
                            tint = MaterialTheme.colorScheme.error,
                            contentDescription = null,
                        )
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.history_actions_copy)) },
                    onClick = {
                        actionsMenuExpanded = false
                        onCopy()
                    },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_content_copy),
                            contentDescription = null,
                        )
                    },
                )
            }
        }
    }
}
