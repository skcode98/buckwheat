package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.ui.PrimaryAction
import com.danilkinkin.buckwheat.accounts.*
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import com.danilkinkin.buckwheat.accounts.AccountActivity
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.YearMonth
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.accounts.AccountColors
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.ImeAwareAlertDialog
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.util.parseMoneyInput
import com.danilkinkin.buckwheat.util.parsePositiveMoney
import java.math.RoundingMode
import com.danilkinkin.buckwheat.ui.featureCardColors
import com.danilkinkin.buckwheat.ui.featureCardShape
import java.math.BigDecimal

const val ACCOUNTS_SHEET = "accounts"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsSheet(
    initialEditId: Long? = null,
    viewModel: AccountsViewModel = hiltViewModel(),
    appViewModel: AppViewModel = hiltViewModel(),
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val allAccounts by viewModel.allAccounts.collectAsStateWithLifecycle()
    var balanceMode by rememberSaveable { mutableStateOf(false) }
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val history by viewModel.paymentHistory.collectAsStateWithLifecycle()
    val balances by viewModel.balances.collectAsStateWithLifecycle()
    val balanceSnapshots by viewModel.balanceSnapshots.collectAsStateWithLifecycle()
    val transfers by viewModel.transfers.collectAsStateWithLifecycle()
    val currency by viewModel.currency.collectAsStateWithLifecycle()

    var editingId by remember { mutableStateOf<Long?>(null) }
    var nameText by remember { mutableStateOf("") }
    var bankGroup by remember { mutableStateOf("") }
    var debitCards by remember { mutableStateOf("") }
    var defaultMethod by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(AccountType.CASH) }
    var currencyText by remember { mutableStateOf("") }
    var balanceText by remember { mutableStateOf("") }
    var creditLimitText by remember { mutableStateOf("") }
    var iconName by remember { mutableStateOf("") }
    var colorIndex by remember { mutableStateOf(-1) }
    var last4Text by remember { mutableStateOf("") }
    var showTransfer by remember { mutableStateOf(false) }
    var transferFromId by remember { mutableStateOf<Long?>(null) }
    var transferToId by remember { mutableStateOf<Long?>(null) }
    var transferAmountText by remember { mutableStateOf("") }
    var archiveTarget by remember { mutableStateOf<Account?>(null) }
    var transferDeleteTarget by remember { mutableStateOf<Transaction?>(null) }
    var showTransferConfirm by remember { mutableStateOf(false) }
    var showForm by remember { mutableStateOf(false) }
    var reconcileTarget by remember { mutableStateOf<Account?>(null) }
    var reconcileBalanceText by remember { mutableStateOf("") }
    var reconcileNoteText by remember { mutableStateOf("") }
    var reconcileDate by remember { mutableStateOf(java.util.Date()) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val mediumDateFormat = remember { java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM) }

    fun resetForm() {
        editingId = null
        showForm = false
        nameText = ""
        bankGroup = ""
        debitCards = ""
        defaultMethod = ""
        type = AccountType.CASH
        currencyText = ""
        last4Text = ""
        balanceText = ""
        creditLimitText = ""
        iconName = ""
        colorIndex = -1
    }

    fun startEdit(account: Account) {
        editingId = account.id
        showForm = true
        nameText = account.name
        bankGroup = account.bankGroup
        debitCards = account.debitCards
        defaultMethod = account.defaultMethod
        type = account.type
        currencyText = account.currencyCode
        last4Text = account.last4Digits
        balanceText = (balances[account.id] ?: account.initialBalance).toPlainString()
        creditLimitText = if (account.creditLimit.signum() == 0) "" else account.creditLimit.toPlainString()
        iconName = account.icon
        colorIndex = account.color
    }

    // Opened from the account detail sheet with "editAccountId": start editing once the
    // account list has loaded, exactly as if the card had been tapped.
    var consumedInitialEdit by remember { mutableStateOf(false) }
    LaunchedEffect(initialEditId, allAccounts) {
        if (!consumedInitialEdit && initialEditId != null) {
            allAccounts.firstOrNull { it.id == initialEditId }?.let {
                startEdit(it)
                consumedInitialEdit = true
            }
        }
    }

    val parsedBalance = parseMoneyInput(balanceText)
    val parsedCreditLimit = parseMoneyInput(creditLimitText)?.takeIf { it.signum() >= 0 }
    val invalidLimit = type == AccountType.CARD && creditLimitText.isNotBlank() && parsedCreditLimit == null
    val source = accounts.firstOrNull { it.id == transferFromId }
    val destination = accounts.firstOrNull { it.id == transferToId }
    val parsedTransferAmount = parsePositiveMoney(transferAmountText)
    val compatible = AccountBalances.canTransfer(source, destination, currency.value.orEmpty())
    val canTransfer = compatible && parsedTransferAmount != null && !NumberDisplayConfig.maskAmounts
    val last4Valid = last4Text.isBlank() || last4Text.trim().matches(Regex("""\d{4}"""))
    val bankName = if (type == AccountType.BANK || type == AccountType.CARD) bankGroup.trim() else ""
    val cards = if (type == AccountType.BANK) debitCards.trim() else ""
    val draft = Account(nameText, type, debitCards = cards, defaultMethod = defaultMethod)
    val canSave = nameText.isNotBlank() && cards.split(',').none { card -> card.count { it.isDigit() } > 4 } &&
        (balanceText.isBlank() || parsedBalance != null) && last4Valid && !invalidLimit

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    val formScroll = rememberScrollState()
    val listScroll = rememberScrollState()
    LaunchedEffect(showForm, editingId) { if (showForm) formScroll.scrollTo(0) }
    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(when {
                !showForm -> R.string.accounts_title
                editingId == null -> R.string.account_add
                else -> R.string.account_edit
            }))
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(if (showForm) formScroll else listScroll)
                    .padding(start = 16.dp, end = 16.dp, bottom = navigationBarHeight),
            ) {
                if (!showForm) {
                    if (accounts.isEmpty()) {
                        EmptyState(
                            icon = painterResource(R.drawable.ic_currency),
                            headline = stringResource(R.string.accounts_empty_title),
                            description = stringResource(R.string.accounts_empty_description),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                        )
                    }
                    PaymentViewSelector(balanceMode, { balanceMode = it }, month) { month = it }
                    if (!balanceMode) {
                        val groups = remember(history, allAccounts, month, currency) {
                            paymentGroups(allAccounts, AccountActivity.thisMonth(history, monthStart(month)),
                                AccountBalances.defaultAccountId(allAccounts), currency.value.orEmpty())
                        }
                        PaymentSummary(groups) { id, route ->
                            appViewModel.openSheet(PathState(ACCOUNT_DETAIL_SHEET,
                                mapOf("accountId" to id, "month" to month, "route" to route, "balances" to false)))
                        }
                        Text(
                            stringResource(R.string.payment_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                    if (balanceMode && allAccounts.isNotEmpty()) {
                        // Assets - liabilities in the display currency. Other currencies are
                        // listed as-is: no FX rate is invented.
                        val netWorth = remember(allAccounts, balances, currency) {
                            AccountBalances.netWorth(allAccounts, balances, currency.value.orEmpty())
                        }
                        Card(
                            colors = featureCardColors(),
                            shape = featureCardShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        ) {
                            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                                Text(
                                    text = stringResource(R.string.net_worth_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = formatBalance(netWorth.converted.net, netWorth.displayCurrency),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (netWorth.converted.net.signum() < 0) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.net_worth_assets),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = formatBalance(netWorth.converted.assets, netWorth.displayCurrency),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (netWorth.converted.assets.signum() < 0) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                        )
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.net_worth_liabilities),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = formatBalance(netWorth.converted.liabilities, netWorth.displayCurrency),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (netWorth.converted.liabilities.signum() > 0) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                        )
                                    }
                                }
                                if (netWorth.converted.hasOverdrawn) {
                                    Text(
                                        text = stringResource(
                                            R.string.net_worth_overdrawn_warning,
                                            formatBalance(
                                                netWorth.converted.overdrawn,
                                                netWorth.displayCurrency,
                                            ),
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                                netWorth.excluded.forEach { foreign ->
                                    Text(
                                        text = stringResource(
                                            R.string.net_worth_excluded_currency,
                                            formatBalance(foreign.net, foreign.currencyCode),
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (balanceMode) accounts.forEach { account ->
                        val accent = AccountColors.colorForAccount(account)
                        val accountType = stringResource(accountTypeLabel(account.type))
                        val accountDescription = if (account.last4Digits.isBlank()) {
                            accountType
                        } else {
                            stringResource(
                                R.string.account_type_ending_in,
                                accountType,
                                account.last4Digits,
                            )
                        }
                        Card(
                            onClick = {
                                appViewModel.openSheet(
                                    PathState(ACCOUNT_DETAIL_SHEET, mapOf("accountId" to account.id, "month" to month, "balances" to balanceMode)),
                                )
                            },
                            colors = featureCardColors(),
                            shape = featureCardShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    color = accent.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.size(46.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(AccountColors.iconForAccount(account)),
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(23.dp),
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 12.dp, end = 8.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = account.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (account.isDefault) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                shape = CircleShape,
                                                modifier = Modifier.padding(start = 6.dp),
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.account_default_badge),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = accountDescription,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 3.dp),
                                    )
                                    if (balanceMode) AccountBalances.creditCardState(
                                        account,
                                        balances[account.id] ?: account.initialBalance,
                                    )?.let { cardState ->
                                        Text(
                                            text = if (cardState.available.signum() < 0) stringResource(
                                                R.string.card_above_limit,
                                                formatBalance(cardState.available.abs(), account.currencyCode),
                                            ) else stringResource(
                                                R.string.account_card_available_of,
                                                formatBalance(cardState.available, account.currencyCode),
                                                formatBalance(account.creditLimit, account.currencyCode),
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 2.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = formatBalance(balances[account.id], account.currencyCode),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (balanceMode && (balances[account.id] ?: BigDecimal.ZERO).signum() < 0) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    painter = painterResource(R.drawable.ic_arrow_right),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    val archived = allAccounts.filter { it.archived }
                    if (balanceMode && archived.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.account_archived_section),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                        )
                        archived.forEach { account ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = account.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = formatBalance(balances[account.id], account.currencyCode),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(onClick = { viewModel.unarchive(account) }) {
                                    Text(stringResource(R.string.account_unarchive))
                                }
                            }
                        }
                    }

                    if (balanceMode && !NumberDisplayConfig.maskAmounts && transfers.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.account_recent_transfers),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                        )
                        val accountNamesById = allAccounts.associate { it.id to it.name }
                        transfers.forEach { transfer ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = "${accountNamesById[transfer.accountId] ?: "?"} → " +
                                            "${accountNamesById[transfer.toAccountId] ?: "?"}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = java.text.DateFormat.getDateInstance(
                                            java.text.DateFormat.SHORT,
                                        ).format(transfer.date) +
                                            " · " + NumberDisplayConfig.displayAmount(transfer.value.setScale(2, RoundingMode.HALF_EVEN).toPlainString()),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = { transferDeleteTarget = transfer }) {
                                    Text(
                                        stringResource(R.string.screenshot_import_delete),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }

                }
                if (NumberDisplayConfig.maskAmounts) {
                    RevealAmounts()
                    return@Column
                }
                if (!showForm) {
                    PrimaryAction(
                        onClick = {
                            resetForm()
                            showForm = true
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    ) {
                        Text(stringResource(R.string.account_add))
                    }
                    if (balanceMode && accounts.size > 1 && !showTransfer) {
                        OutlinedButton(
                            onClick = {
                                transferFromId = accounts.firstOrNull()?.id
                                transferToId = accounts.firstOrNull { it.id != transferFromId }?.id
                                showTransfer = true
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        ) {
                            Text(stringResource(R.string.account_transfer))
                        }
                    }
                } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                    shape = featureCardShape,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                ) {
                    Column(Modifier.padding(20.dp)) {
                    OutlinedTextField(
                        value = nameText,
                        onValueChange = { nameText = it },
                        label = { Text(stringResource(R.string.account_name)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        shape = MaterialTheme.shapes.large,
                        singleLine = true,
                    )

                    FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        AccountType.entries.forEach { accountType ->
                            FilterChip(
                                selected = accountType == type &&
                                    (accountType != AccountType.WALLET || defaultMethod != "LITE"),
                                onClick = {
                                    type = accountType
                                    if (accountType == AccountType.WALLET) defaultMethod = "WALLET"
                                },
                                label = { Text(stringResource(accountTypeLabel(accountType))) },
                                leadingIcon = { Icon(painterResource(AccountColors.iconForType(accountType)),
                                    null, Modifier.size(18.dp)) },
                                modifier = Modifier.padding(end = 8.dp),
                            )
                            if (accountType == AccountType.WALLET) {
                                FilterChip(
                                    selected = type == AccountType.WALLET && defaultMethod == "LITE",
                                    onClick = {
                                        type = AccountType.WALLET
                                        defaultMethod = "LITE"
                                    },
                                    label = { Text(stringResource(R.string.method_lite)) },
                                    leadingIcon = {
                                        Icon(painterResource(R.drawable.ic_payment_mobile), null, Modifier.size(18.dp))
                                    },
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                            }
                        }
                    }

                    if (type == AccountType.BANK || type == AccountType.CARD) {
                        OutlinedTextField(bankGroup, { bankGroup = it }, singleLine = true,
                            label = { Text(stringResource(R.string.method_bank)) },
                            supportingText = { Text(stringResource(R.string.method_bank_hint)) },
                            modifier = Modifier.fillMaxWidth())
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            accounts.filter { it.type == AccountType.BANK && it.id != editingId }
                                .map { it.bankGroup.ifBlank { it.name } }.distinct().forEach { bank ->
                                    FilterChip(bankGroup == bank, { bankGroup = bank }, { Text(bank) },
                                        modifier = Modifier.padding(end = 8.dp))
                                }
                        }
                    }
                    if (type == AccountType.BANK) {
                        OutlinedTextField(debitCards, { debitCards = it }, singleLine = true,
                            label = { Text(stringResource(R.string.method_cards)) },
                            supportingText = { Text(stringResource(R.string.method_cards_hint)) },
                            isError = cards.split(',').any { card -> card.count { it.isDigit() } > 4 },
                            modifier = Modifier.fillMaxWidth())
                    }
                    if (type == AccountType.WALLET) {
                        Text(stringResource(R.string.method_wallet_hint),
                            style = MaterialTheme.typography.bodySmall)
                    } else if (draft.methodChoices().size > 1) {
                        Text(stringResource(R.string.method_default), style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(top = 12.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            draft.methodChoices().forEach { key ->
                                FilterChip(draft.preferredMethod() == key, { defaultMethod = key },
                                    { Text(methodLabel(key)) }, modifier = Modifier.padding(end = 8.dp))
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.account_look),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Row(
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AccountColors.iconNames.forEach { name ->
                            val selected = iconName == name
                            Surface(
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .size(40.dp)
                                    .clickable { iconName = if (selected) "" else name },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(AccountColors.iconAt(name) ?: R.drawable.ic_label),
                                        contentDescription = null,
                                        tint = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                    Row(modifier = Modifier.padding(top = 8.dp)) {
                        repeat(AccountColors.paletteSize) { index ->
                            val selected = colorIndex == index
                            val circleShape = CircleShape
                            Box(
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .size(32.dp)
                                    .clip(circleShape)
                                    .background(AccountColors.colorAt(index))
                                    .clickable { colorIndex = if (selected) -1 else index }
                                    .then(
                                        if (selected) {
                                            Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, circleShape)
                                        } else {
                                            Modifier
                                        },
                                    ),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = currencyText,
                        onValueChange = { currencyText = it },
                        label = { Text(stringResource(R.string.account_currency_code)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        shape = MaterialTheme.shapes.large,
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = last4Text,
                        onValueChange = { last4Text = it },
                        label = { Text(stringResource(R.string.account_last4_digits)) },
                        isError = !last4Valid,
                        supportingText = {
                            if (!last4Valid) Text(stringResource(R.string.account_last4_invalid))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        shape = MaterialTheme.shapes.large,
                        singleLine = true,
                    )
                    if (type == AccountType.CARD) {
                        OutlinedTextField(
                            value = creditLimitText,
                            isError = invalidLimit,
                            onValueChange = { creditLimitText = it },
                            label = { Text(stringResource(R.string.account_credit_limit)) },
                            supportingText = { Text(stringResource(R.string.account_credit_limit_hint)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            shape = MaterialTheme.shapes.large,
                            singleLine = true,
                        )
                    }
                    OutlinedTextField(
                        value = balanceText,
                        isError = balanceText.isNotBlank() && parsedBalance == null,
                        onValueChange = { balanceText = it },
                        label = {
                            Text(
                                stringResource(
                                    if (editingId == null) {
                                        R.string.account_initial_balance
                                    } else {
                                        R.string.account_current_balance
                                    },
                                ),
                            )
                        },
                        supportingText = {
                            if (editingId != null) Text(stringResource(R.string.account_balance_hint))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        shape = MaterialTheme.shapes.large,
                        singleLine = true,
                    )

                    // Balance checkpoints: a confirmed real balance supersedes older history.
                    val checkpointAccount = editingId?.let { id -> allAccounts.firstOrNull { it.id == id } }
                    if (checkpointAccount != null) {
                        val accountSnapshots = balanceSnapshots.filter { it.accountId == checkpointAccount.id }
                        Text(
                            text = stringResource(R.string.account_checkpoints),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 14.dp),
                        )
                        accountSnapshots.forEach { snapshot ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = mediumDateFormat.format(snapshot.date) +
                                            " · " + NumberDisplayConfig.displayAmount(snapshot.balance.setScale(2, RoundingMode.HALF_EVEN).toPlainString()),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    if (snapshot.note.isNotBlank()) {
                                        Text(
                                            text = snapshot.note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                TextButton(onClick = { viewModel.deleteBalanceSnapshot(snapshot.id) }) {
                                    Text(
                                        stringResource(R.string.screenshot_import_delete),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                        if (accountSnapshots.isEmpty()) {
                            Text(
                                text = stringResource(R.string.account_checkpoints_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        TextButton(
                            onClick = {
                                reconcileTarget = checkpointAccount
                                reconcileBalanceText = (balances[checkpointAccount.id]
                                    ?: checkpointAccount.initialBalance).toPlainString()
                                reconcileNoteText = ""
                                reconcileDate = java.util.Date()
                            },
                        ) {
                            Text(stringResource(R.string.account_reconcile))
                        }
                    }

                    }
                    }
                }
                if (showTransfer && !showForm && !NumberDisplayConfig.maskAmounts) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                text = stringResource(R.string.account_transfer),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(R.string.account_transfer_from),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(top = 4.dp),
                            ) {
                                accounts.forEachIndexed { index, account ->
                                    if (index > 0) Spacer(Modifier.width(8.dp))
                                    FilterChip(
                                        selected = account.id == transferFromId,
                                        onClick = { transferFromId = account.id },
                                        label = { Text(account.name) },
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.account_transfer_to),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(top = 4.dp),
                            ) {
                                accounts.forEachIndexed { index, account ->
                                    if (index > 0) Spacer(Modifier.width(8.dp))
                                    FilterChip(
                                        selected = account.id == transferToId,
                                        onClick = { transferToId = account.id },
                                        label = { Text(account.name) },
                                    )
                                }
                            }
                            OutlinedTextField(
                                shape = MaterialTheme.shapes.large,
                                value = transferAmountText,
                                isError = transferAmountText.isNotBlank() && parsedTransferAmount == null,
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal,
                                ),
                                onValueChange = { transferAmountText = it },
                                label = { Text(stringResource(R.string.account_transfer_amount)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                                singleLine = true,
                            )
                            val warning = when {
                                source != null && destination != null && source.id != destination.id && !compatible ->
                                    R.string.transfer_currency_mismatch
                                transferAmountText.isNotBlank() && parsedTransferAmount == null ->
                                    R.string.positive_money_required
                                else -> null
                            }
                            if (warning != null) Text(stringResource(warning), color = MaterialTheme.colorScheme.error)
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(onClick = { showTransfer = false }) {
                                    Text(stringResource(R.string.cancel))
                                }
                                PrimaryAction(
                                    onClick = { showTransferConfirm = true },
                                    enabled = canTransfer,
                                    modifier = Modifier.padding(start = 8.dp),
                                ) {
                                    Text(stringResource(R.string.account_transfer))
                                }
                            }
                        }
                    }
                }
            }
            if (showForm && !NumberDisplayConfig.maskAmounts) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp,
                    bottom = navigationBarHeight), verticalAlignment = Alignment.CenterVertically) {
                    val editing = allAccounts.firstOrNull { it.id == editingId }
                    if (editing != null) {
                        var menu by remember(editing.id) { mutableStateOf(false) }
                        Box {
                            IconButton({ menu = true }) {
                                Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.account_actions_more))
                            }
                            DropdownMenu(menu, { menu = false }) {
                                if (!editing.isDefault && !editing.archived) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.account_set_default)) },
                                        onClick = { menu = false; viewModel.setDefault(editing.id) })
                                }
                                DropdownMenuItem(text = {
                                    Text(stringResource(R.string.account_archive), color = MaterialTheme.colorScheme.error)
                                }, enabled = accounts.size > 1, onClick = { menu = false; archiveTarget = editing })
                            }
                        }
                    }
                    TextButton(onClick = { resetForm() }) { Text(stringResource(R.string.cancel)) }
                    Spacer(Modifier.weight(1f))
                    PrimaryAction(
                        onClick = {
                            val currentId = editingId

                            if (currentId == null) {
                                viewModel.create(
                                    nameText, type, currencyText,
                                    parsedBalance ?: BigDecimal.ZERO, last4Text,
                                    creditLimit = parsedCreditLimit ?: BigDecimal.ZERO,
                                    icon = iconName,
                                    color = colorIndex,
                                    bankGroup = bankName,
                                    debitCards = cards,
                                    defaultMethod = draft.preferredMethod().orEmpty(),
                                )
                            } else {
                                val existing = allAccounts.firstOrNull { it.id == currentId }
                                if (existing != null) {
                                    // The field shows the CURRENT balance while editing; store
                                    // the opening balance that produces exactly that number.
                                    val initial = parsedBalance?.let { target ->
                                        AccountBalances.initialForTargetBalance(
                                            targetBalance = target,
                                            currentBalance = balances[existing.id]
                                                ?: existing.initialBalance,
                                            currentInitial = existing.initialBalance,
                                        )
                                    } ?: existing.initialBalance
                                    viewModel.update(
                                        existing.copy(
                                            name = nameText.trim(),
                                            type = type,
                                            currencyCode = currencyText.trim(),
                                            last4Digits = last4Text.trim(),
                                            initialBalance = initial,
                                            creditLimit = parsedCreditLimit ?: existing.creditLimit,
                                            icon = iconName,
                                            color = colorIndex,
                                            bankGroup = bankName,
                                            debitCards = cards,
                                            defaultMethod = draft.preferredMethod().orEmpty(),
                                        ).also { it.id = existing.id },
                                    )
                                }
                            }
                            resetForm()
                        },
                        enabled = canSave,
                    ) {
                        Text(stringResource(R.string.account_save))
                    }
                }
            }
        }
    }

    if (NumberDisplayConfig.maskAmounts) return
    reconcileTarget?.let { account ->
        ImeAwareAlertDialog(
            onDismissRequest = { reconcileTarget = null },
            title = { Text(stringResource(R.string.account_reconcile), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.account_reconcile_hint) + " " +
                            (balances[account.id] ?: account.initialBalance).toPlainString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = reconcileBalanceText,
                        onValueChange = { reconcileBalanceText = it },
                        label = { Text(stringResource(R.string.account_real_balance)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    OutlinedTextField(
                        value = reconcileNoteText,
                        onValueChange = { reconcileNoteText = it },
                        label = { Text(stringResource(R.string.account_checkpoint_note)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    Text(
                        text = stringResource(
                            R.string.account_checkpoint_as_of,
                            mediumDateFormat.format(reconcileDate),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable {
                                val calendar = java.util.Calendar.getInstance()
                                calendar.time = reconcileDate
                                android.app.DatePickerDialog(
                                    context,
                                    { _, year, month, day ->
                                        val picked = java.util.Calendar.getInstance()
                                        // A picked day means the balance at the END of it, so
                                        // every movement of that day is absorbed.
                                        picked.set(year, month, day, 23, 59, 59)
                                        reconcileDate = picked.time
                                    },
                                    calendar.get(java.util.Calendar.YEAR),
                                    calendar.get(java.util.Calendar.MONTH),
                                    calendar.get(java.util.Calendar.DAY_OF_MONTH),
                                ).show()
                            }
                            .padding(top = 12.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = parseMoneyInput(reconcileBalanceText) != null,
                    onClick = {
                        val parsed = parseMoneyInput(reconcileBalanceText)
                            ?: return@TextButton
                        viewModel.saveBalanceSnapshot(
                            account.id, parsed, reconcileDate, reconcileNoteText,
                        )
                        reconcileTarget = null
                    },
                ) {
                    Text(stringResource(R.string.account_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { reconcileTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    archiveTarget?.let { account ->
        AlertDialog(
            onDismissRequest = { archiveTarget = null },
            title = { Text(stringResource(R.string.account_archive_confirm_title), style = MaterialTheme.typography.titleLarge) },
            text = { Text(stringResource(R.string.account_archive_confirm_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.archive(account)
                        archiveTarget = null
                        resetForm()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.account_archive))
                }
            },
            dismissButton = {
                TextButton(onClick = { archiveTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showTransferConfirm && canTransfer && source != null && destination != null && parsedTransferAmount != null) {
        val amountText = formatBalance(
            parsedTransferAmount.setScale(2, RoundingMode.UNNECESSARY),
            AccountBalances.resolveCurrencyCode(source.currencyCode, currency.value.orEmpty()),
        )
        AlertDialog(
            onDismissRequest = { showTransferConfirm = false },
            title = { Text(stringResource(R.string.account_transfer_confirm_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    stringResource(
                        R.string.account_transfer_confirm_text,
                        "$amountText: ${source.name} → ${destination.name}",
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.transfer(source.id, destination.id, parsedTransferAmount)
                        showTransferConfirm = false
                        showTransfer = false
                        transferAmountText = ""
                    },
                ) {
                    Text(stringResource(R.string.account_transfer))
                }
            },
            dismissButton = {
                TextButton(onClick = { showTransferConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    transferDeleteTarget?.let { transfer ->
        AlertDialog(
            onDismissRequest = { transferDeleteTarget = null },
            title = { Text(stringResource(R.string.account_transfer_delete_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(NumberDisplayConfig.displayAmount(transfer.value.setScale(2, RoundingMode.HALF_EVEN).toPlainString()))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteTransfer(transfer.uid)
                        transferDeleteTarget = null
                    },
                ) {
                    Text(
                        stringResource(R.string.screenshot_import_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { transferDeleteTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@StringRes
internal fun accountTypeLabel(type: AccountType): Int = when (type) {
    AccountType.CASH -> R.string.account_type_cash
    AccountType.BANK -> R.string.account_type_bank
    AccountType.CARD -> R.string.account_type_card
    AccountType.WALLET -> R.string.account_type_wallet
    AccountType.OTHER -> R.string.account_type_other
}

internal fun formatBalance(balance: BigDecimal?, currencyCode: String): String =
    NumberDisplayConfig.displayAmount(AccountBalances.formatAmount(balance, currencyCode))
