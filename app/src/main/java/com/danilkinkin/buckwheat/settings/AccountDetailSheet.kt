package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.accounts.AccountActivity
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.accounts.AccountColors
import com.danilkinkin.buckwheat.analytics.categoriesChart.CapProgressBar
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.ui.featureCardShape
import java.math.BigDecimal
import java.text.DateFormat

const val ACCOUNT_DETAIL_SHEET = "accountDetail"

// One account up close: real balance, this month's in/out, a 6-month trend and the
// account's own transaction list. Read-only - editing stays in the Accounts sheet.
@Composable
fun AccountDetailSheet(
    accountId: Long?,
    onClose: () -> Unit,
    onEdit: (Account) -> Unit,
    viewModel: AccountsViewModel = hiltViewModel(),
) {
    val allAccounts by viewModel.allAccounts.collectAsStateWithLifecycle()
    val balances by viewModel.balances.collectAsStateWithLifecycle()
    val balanceSnapshots by viewModel.balanceSnapshots.collectAsStateWithLifecycle()
    val transactions by viewModel.allTransactions.collectAsStateWithLifecycle()
    val navigationBarHeight = androidx.compose.ui.unit.max(
        com.danilkinkin.buckwheat.LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    val account = allAccounts.firstOrNull { it.id == accountId }
    val defaultAccountId = AccountBalances.defaultAccountId(allAccounts)
    val accountRows = remember(transactions, accountId, defaultAccountId) {
        accountId?.let { id -> AccountActivity.rowsFor(transactions, id, defaultAccountId) }.orEmpty()
    }

    Surface(Modifier.padding(top = LocalBottomSheetScrollState.current.topPadding)) {
        Column {
            Row(
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back),
                        contentDescription = stringResource(R.string.account_detail_back),
                    )
                }
                Text(
                    text = account?.name.orEmpty(),
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            if (account == null) {
                EmptyState(
                    description = stringResource(R.string.accounts_empty_title),
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                )
                return@Column
            }
            val accent = AccountColors.colorForAccount(account)
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = navigationBarHeight),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                    shape = featureCardShape,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = accent.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.size(46.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(AccountColors.iconForAccount(account)),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(23.dp),
                                )
                            }
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(
                                text = formatBalance(balances[account.id], account.currencyCode),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if ((balances[account.id] ?: BigDecimal.ZERO).signum() < 0) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                            Text(
                                text = stringResource(accountTypeLabel(account.type)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { onEdit(account) }) {
                            Text(stringResource(R.string.account_detail_edit))
                        }
                    }
                }

                // No anchor (opening balance or checkpoint): the number above is just the
                // transaction history, which is exactly how a bank account drifts into a
                // surprising minus. Offer the existing edit/balance flow instead of a new
                // screen to correct it.
                val hasSnapshot = balanceSnapshots.any { it.accountId == account.id }
                if (!hasSnapshot && account.initialBalance.signum() == 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.account_balance_derived),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onEdit(account) }) {
                            Text(stringResource(R.string.account_set_current_balance))
                        }
                    }
                }

                val cardState = AccountBalances.creditCardState(
                    account,
                    balances[account.id] ?: account.initialBalance,
                )
                if (cardState != null) {
                    val percent = (cardState.utilisation ?: BigDecimal.ZERO)
                        .multiply(BigDecimal(100))
                        .setScale(0, java.math.RoundingMode.HALF_UP)
                    Text(
                        text = stringResource(R.string.account_card_utilisation),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.account_card_available) + " " +
                                formatBalance(cardState.available.setScale(2), account.currencyCode),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "$percent%",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (percent >= BigDecimal(80)) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    CapProgressBar(
                        progress = cardState.outstanding,
                        cap = account.creditLimit,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                    Text(
                        text = stringResource(
                            R.string.account_card_used,
                            formatBalance(cardState.outstanding.setScale(2), account.currencyCode),
                            formatBalance(account.creditLimit.setScale(2), account.currencyCode),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    if (cardState.overpaid) {
                        Text(
                            text = stringResource(R.string.account_card_overpaid),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }

                val monthIn = remember(accountRows) { AccountActivity.thisMonth(accountRows).filter { AccountActivity.effectFor(it, account.id, defaultAccountId) > BigDecimal.ZERO }.sumOf { AccountActivity.effectFor(it, account.id, defaultAccountId) } }
                val monthOut = remember(accountRows) { AccountActivity.thisMonth(accountRows).filter { AccountActivity.effectFor(it, account.id, defaultAccountId) < BigDecimal.ZERO }.sumOf { AccountActivity.effectFor(it, account.id, defaultAccountId) } }
                Text(
                    text = stringResource(R.string.account_detail_this_month),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryCell(
                        label = stringResource(R.string.account_detail_in),
                        amount = monthIn,
                        currencyCode = account.currencyCode,
                        modifier = Modifier.weight(1f),
                    )
                    SummaryCell(
                        label = stringResource(R.string.account_detail_out),
                        amount = monthOut,
                        currencyCode = account.currencyCode,
                        modifier = Modifier.weight(1f),
                    )
                    SummaryCell(
                        label = stringResource(R.string.account_detail_net),
                        amount = monthIn + monthOut,
                        currencyCode = account.currencyCode,
                        modifier = Modifier.weight(1f),
                    )
                }

                val trend = remember(accountRows) { AccountActivity.monthlyNet(accountRows, account.id, defaultAccountId, months = 6) }
                if (trend.any { it.second.signum() != 0 }) {
                    Text(
                        text = stringResource(R.string.account_detail_trend),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
                    )
                    val maxTrend = trend.maxOf { it.second.abs() }
                    trend.forEach { (label, net) ->
                        val barFraction = if (maxTrend.signum() == 0) {
                            0f
                        } else {
                            net.abs()
                                .divide(maxTrend, 4, java.math.RoundingMode.HALF_UP)
                                .toFloat()
                                .coerceIn(0f, 1f)
                        }
                        val barColor = if (net.signum() < 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.width(72.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(barFraction)
                                        .fillMaxHeight()
                                        .background(barColor),
                                )
                            }
                            Text(
                                text = formatBalance(net.setScale(2), account.currencyCode),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = barColor,
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(118.dp).padding(start = 10.dp),
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.account_detail_recent),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
                )
                if (accountRows.isEmpty()) {
                    EmptyState(
                        description = stringResource(R.string.account_detail_empty),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    )
                } else {
                    val dateFormat = remember { DateFormat.getDateInstance(DateFormat.SHORT) }
                    accountRows.take(50).forEach { row ->
                        val effect = AccountActivity.effectFor(row, account.id, defaultAccountId)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = row.comment.ifBlank { row.type.label() },
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = dateFormat.format(row.date),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = (if (effect.signum() > 0) "+" else "") +
                                    formatBalance(effect.setScale(2), account.currencyCode),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = when {
                                    effect.signum() < 0 -> MaterialTheme.colorScheme.error
                                    effect.signum() > 0 -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
                Spacer(Modifier.padding(bottom = 8.dp))
            }
        }
    }
}

@Composable
private fun SummaryCell(
    label: String,
    amount: BigDecimal,
    currencyCode: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        shape = featureCardShape,
        modifier = modifier,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatBalance(amount.setScale(2), currencyCode),
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = if (amount.signum() < 0) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// Net effect of one transaction on the given account lives in AccountActivity (pure +
// unit-tested); the sheet only formats.
private fun TransactionType.label(): String = when (this) {
    TransactionType.INCOME -> "Income"
    TransactionType.SPENT -> "Spend"
    TransactionType.TRANSFER -> "Transfer"
    TransactionType.SET_DAILY_BUDGET -> "Budget"
}
