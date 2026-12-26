package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.accounts.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.clickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.platform.LocalContext
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.util.numberFormat
import java.time.YearMonth
import java.time.ZoneId
import java.util.Date
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.ui.featureCardShape
import java.math.BigDecimal
import java.text.DateFormat

const val ACCOUNT_DETAIL_SHEET = "accountDetail"

internal fun monthStart(key: String): Date =
    Date.from(YearMonth.parse(key).atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant())

@Composable
internal fun paymentAmount(value: BigDecimal, code: String): String =
    numberFormat(LocalContext.current, value, ExtendCurrency.getInstance(code), exact = true).trim()

@Composable
internal fun PaymentViewSelector(
    balances: Boolean,
    changeMode: (Boolean) -> Unit,
    month: String,
    showActivityMonth: Boolean = false,
    changeMonth: (String) -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!balances, { changeMode(false) }, { Text(stringResource(R.string.payment_spending)) })
        FilterChip(balances, { changeMode(true) }, { Text(stringResource(R.string.payment_balances)) })
    }
    if (balances && !showActivityMonth) return
    TextButton(onClick = { picking = true }) {
        Icon(painterResource(R.drawable.ic_calendar), null)
        Spacer(Modifier.width(8.dp))
        Text(monthLabel(month))
    }
    if (picking) MonthPicker(month, monthOptions(month), { picking = false }, clearLabel = null) {
        if (it != null) changeMonth(it)
        picking = false
    }
}

@Composable
fun AccountDetailSheet(
    accountId: Long?,
    initialMonth: String? = null,
    initialBalances: Boolean = false,
    initialRoute: String? = null,
    onClose: () -> Unit,
    onEdit: (Account) -> Unit,
    viewModel: AccountsViewModel = hiltViewModel(),
) {
    val allAccounts by viewModel.allAccounts.collectAsStateWithLifecycle()
    val balances by viewModel.balances.collectAsStateWithLifecycle()
    val balanceSnapshots by viewModel.balanceSnapshots.collectAsStateWithLifecycle()
    var balanceMode by rememberSaveable(accountId) { mutableStateOf(initialBalances) }
    var month by rememberSaveable(accountId) { mutableStateOf(initialMonth ?: YearMonth.now().toString()) }
    val payments by viewModel.paymentRows.collectAsStateWithLifecycle()
    val navigationBarHeight = androidx.compose.ui.unit.max(
        com.danilkinkin.buckwheat.LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    val account = allAccounts.firstOrNull { it.id == accountId }
    val defaultAccountId = AccountBalances.defaultAccountId(allAccounts)
    var route by rememberSaveable(accountId, initialRoute) { mutableStateOf(initialRoute) }
    val accountRows = remember(payments, accountId, defaultAccountId, month, balanceMode, route) {
        val start = monthStart(month)
        val end = monthStart(YearMonth.parse(month).plusMonths(1).toString())
        payments.filter { payment ->
            val row = payment.transaction
            accountId != null && row.date >= start && row.date < end && !row.isDeleted && !row.isBudgetMarker &&
                (balanceMode || (row.type == TransactionType.SPENT && matchesPaymentRoute(route, row.paymentMethod))) &&
                AccountActivity.involves(row, accountId, defaultAccountId)
        }.sortedByDescending { it.transaction.date }
    }
    val total = remember(accountRows) { accountRows.sumOf { it.transaction.value } }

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
                PaymentViewSelector(balanceMode, { balanceMode = it }, month, showActivityMonth = true) { month = it }
                if (!balanceMode && route != null) {
                    val label = methodLabel(route?.ifEmpty { null })
                    FilterChip(true, { route = null }, { Text(label) }, trailingIcon = {
                        Icon(painterResource(R.drawable.ic_close),
                            stringResource(R.string.remove_selection, label), Modifier.size(18.dp))
                    })
                }
                Surface(
                    color = if (balanceMode) MaterialTheme.colorScheme.surfaceVariant else accent.copy(alpha = 0.12f),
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
                                text = if (balanceMode) formatBalance(balances[account.id], account.currencyCode)
                                else paymentAmount(total, account.currencyCode),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (balanceMode && (balances[account.id] ?: BigDecimal.ZERO).signum() < 0) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                            Text(
                                text = if (balanceMode) stringResource(R.string.account_current_balance)
                                else stringResource(R.string.payment_count, accountRows.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { onEdit(account) }) {
                            Text(stringResource(R.string.account_detail_edit))
                        }
                    }
                }

                if (balanceMode) {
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

                } else if (accountRows.isNotEmpty()) {
                    Row(
                        modifier = Modifier.padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SummaryCell(
                            stringResource(R.string.payment_average),
                            total.divide(BigDecimal(accountRows.size), 2, java.math.RoundingMode.HALF_UP),
                            account.currencyCode, Modifier.weight(1f),
                        )
                        SummaryCell(
                            stringResource(R.string.payment_largest),
                            accountRows.maxOf { it.transaction.value }, account.currencyCode, Modifier.weight(1f),
                        )
                    }
                }

                Text(
                    text = monthLabel(month),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
                )
                if (accountRows.isEmpty()) {
                    EmptyState(
                        description = stringResource(if (balanceMode) R.string.account_detail_empty else R.string.payment_empty),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    )
                } else {
                    val dateFormat = remember { DateFormat.getDateInstance(DateFormat.SHORT) }
                    accountRows.forEach { payment ->
                        val row = payment.transaction
                        var choosing by remember(payment) { mutableStateOf(false) }
                        val effect = if (balanceMode) AccountActivity.effectFor(row, account.id, defaultAccountId) else row.value
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable(
                                enabled = row.type == TransactionType.SPENT && account.methodChoices().isNotEmpty(),
                                onClickLabel = stringResource(R.string.method_choose),
                            ) { choosing = true }.padding(vertical = 8.dp),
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
                                    text = if (row.type == TransactionType.SPENT)
                                        stringResource(R.string.method_named, dateFormat.format(row.date), methodLabel(row.paymentMethod))
                                    else dateFormat.format(row.date),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (choosing) DropdownMenu(true, { choosing = false }) {
                                    (account.methodChoices() + listOf(null)).forEach { key ->
                                        DropdownMenuItem(text = { Text(methodLabel(key)) }, onClick = {
                                            viewModel.assignMethod(payment, key)
                                            choosing = false
                                        })
                                    }
                                }
                            }
                            Text(
                                text = if (balanceMode) formatBalance(effect, account.currencyCode)
                                    else paymentAmount(effect, account.currencyCode),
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
                text = paymentAmount(amount, currencyCode),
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
