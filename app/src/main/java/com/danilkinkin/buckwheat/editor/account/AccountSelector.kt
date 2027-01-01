package com.danilkinkin.buckwheat.editor.account

import com.danilkinkin.buckwheat.accounts.*
import androidx.compose.foundation.layout.*
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.text.style.TextOverflow
import com.danilkinkin.buckwheat.settings.routeIcon
import com.danilkinkin.buckwheat.ui.RowIcon
import com.danilkinkin.buckwheat.data.entities.Account
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.settings.methodLabel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.accounts.AccountColors
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.editor.EditorViewModel

// Account and method picker under the category selector. Preselects
// the last-used account (else the pinned default, else the first account) as soon as
// accounts load, so commits always store an explicit account. Selecting a method also
// remembers it as last-used for the next spend.
@Composable
fun AccountSelector(
    editorViewModel: EditorViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
) {
    val accounts by spendsViewModel.accounts.collectAsStateWithLifecycle()
    val multiAccountEnabled by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()
    val lastUsedId by spendsViewModel.lastUsedAccountId.collectAsStateWithLifecycle()
    val selectedId by editorViewModel.currentAccountId.collectAsStateWithLifecycle()
    val method by editorViewModel.currentPaymentMethod.collectAsStateWithLifecycle()
    val mode by editorViewModel.mode.collectAsStateWithLifecycle()

    if (accounts.isEmpty()) return

    val defaultId = com.danilkinkin.buckwheat.accounts.AccountBalances.defaultAccountId(accounts)

    // Preselect only when nothing is chosen yet: overwriting on every accounts/
    // lastUsed emission could clobber the account of a transaction being edited.
    // In single-account mode the target is always the default (never last-used).
    var previouslyEnabled by remember { mutableStateOf(multiAccountEnabled) }
    LaunchedEffect(accounts, lastUsedId, defaultId, multiAccountEnabled, selectedId, mode) {
        val justEnabled = multiAccountEnabled && !previouslyEnabled
        previouslyEnabled = multiAccountEnabled
        if (editorViewModel.editedTransaction != null) return@LaunchedEffect
        if (selectedId != null && accounts.any { it.id == selectedId } &&
            (multiAccountEnabled || selectedId == defaultId)) {
            if (!multiAccountEnabled) editorViewModel.currentPaymentMethod.value = null
            else if (justEnabled && editorViewModel.currentPaymentMethod.value == null) {
                editorViewModel.currentPaymentMethod.value = accounts.first { it.id == selectedId }.preferredMethod()
            }
            return@LaunchedEffect
        }
        val candidates = if (multiAccountEnabled) {
            listOfNotNull(lastUsedId, defaultId)
        } else {
            listOfNotNull(defaultId)
        }
        val target = candidates
            .firstOrNull { id -> accounts.any { it.id == id && !it.archived } }
        if (target != null) {
            editorViewModel.currentAccountId.value = target
            editorViewModel.currentPaymentMethod.value = if (multiAccountEnabled)
                accounts.first { it.id == target }.preferredMethod() else null
        }
    }

    val effectiveId = selectedId ?: defaultId
    if (!multiAccountEnabled) return
    val visibleAccounts = accounts.filterNot { it.archived }
    val selected = visibleAccounts.find { it.id == effectiveId } ?: visibleAccounts.firstOrNull() ?: return
    var showAccountPicker by remember(effectiveId) { mutableStateOf(false) }
    var showMethodPicker by remember(effectiveId, method) { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AccountCompactPicker(
            modifier = Modifier.weight(1.1f),
            icon = painterResource(AccountColors.iconForAccount(selected)),
            label = stringResource(R.string.account_switch_title),
            value = selected.name,
            contentDescription = stringResource(R.string.account_switch_title),
            onClick = { showAccountPicker = true },
        )
        AccountCompactPicker(
            modifier = Modifier.weight(0.9f),
            icon = painterResource(routeIcon(com.danilkinkin.buckwheat.accounts.PaymentMethod.from(method))),
            label = stringResource(R.string.method_choose),
            value = methodLabel(method),
            contentDescription = stringResource(R.string.choose_route),
            onClick = { showMethodPicker = true },
        )
    }

    if (showAccountPicker) {
        AlertDialog(
            onDismissRequest = { showAccountPicker = false },
            title = { Text(stringResource(R.string.account_switch_title), style = MaterialTheme.typography.titleLarge) },
            confirmButton = {
                TextButton(onClick = { showAccountPicker = false }) { Text(stringResource(R.string.cancel)) }
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    visibleAccounts.forEach { account ->
                        val active = account.id == effectiveId
                        Surface(
                            onClick = {
                                editorViewModel.currentAccountId.value = account.id
                                if (editorViewModel.currentPaymentMethod.value == null ||
                                    !account.methodChoices().contains(editorViewModel.currentPaymentMethod.value)) {
                                    editorViewModel.currentPaymentMethod.value = account.preferredMethod()
                                }
                                spendsViewModel.setLastUsedAccountId(account.id)
                                showAccountPicker = false
                            },
                            shape = MaterialTheme.shapes.medium,
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(painterResource(AccountColors.iconForAccount(account)), null, Modifier.size(20.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(account.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (account.bankGroup.isNotBlank() && account.bankGroup != account.name) {
                                        Text(account.bankGroup, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (active) Icon(painterResource(R.drawable.ic_apply), null, Modifier.size(18.dp))
                            }
                        }
                    }
                }
            },
        )
    }

    if (showMethodPicker) {
        val selectedAccount = selected
        val options = selectedAccount.methodChoices() + listOf(null)
        AlertDialog(
            onDismissRequest = { showMethodPicker = false },
            title = { Text(stringResource(R.string.method_choose), style = MaterialTheme.typography.titleLarge) },
            confirmButton = {
                TextButton(onClick = { showMethodPicker = false }) { Text(stringResource(R.string.cancel)) }
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    options.forEach { key ->
                        val active = key == method
                        Surface(
                            onClick = {
                                editorViewModel.currentPaymentMethod.value = key
                                spendsViewModel.setLastUsedAccountId(selectedAccount.id)
                                showMethodPicker = false
                            },
                            shape = MaterialTheme.shapes.medium,
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(painterResource(routeIcon(com.danilkinkin.buckwheat.accounts.PaymentMethod.from(key))), null, Modifier.size(20.dp))
                                Text(methodLabel(key), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                if (active) Icon(painterResource(R.drawable.ic_apply), null, Modifier.size(18.dp))
                            }
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun AccountCompactPicker(
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.painter.Painter,
    label: String,
    value: String,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text(value, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(painterResource(R.drawable.ic_arrow_down), contentDescription, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun RoutePicker(
    accounts: List<Account>,
    selectedId: Long?,
    method: String?,
    dismiss: () -> Unit,
    choose: (Long, String?) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val repository = remember(context) { com.danilkinkin.buckwheat.di.SettingsRepository(context) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val stars by remember(repository) { repository.favourites() }.collectAsStateWithLifecycle(emptySet())
    val favourites = remember(accounts, stars) {
        accounts.flatMap { account ->
            account.methodChoices().filter { "${account.id}:$it" in stars }.map { account to it }
        }
    }
    val groups = remember(accounts) { paymentGroups(accounts, emptyList(), null, "") }
    var opened by remember(groups, selectedId) {
        mutableStateOf(groups.indexOfFirst { group -> group.lines.any { it.account.id == selectedId } })
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.choose_route), style = MaterialTheme.typography.titleLarge) },
        confirmButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (favourites.isNotEmpty()) {
                    Text(stringResource(R.string.pinned_routes), style = MaterialTheme.typography.labelLarge)
                    favourites.forEach { (account, route) ->
                        Surface(onClick = { choose(account.id, route) }, shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primaryContainer) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                BankMark(account.bankGroup.ifBlank { account.name }, account)
                                Column(Modifier.weight(1f)) {
                                    Text(account.name, style = MaterialTheme.typography.titleSmall)
                                    Text(methodLabel(route), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
                groups.forEachIndexed { index, group ->
                    val open = index == opened
                    val first = group.lines.first().account
                    Surface(onClick = { opened = if (open) -1 else index },
                        color = if (open) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.medium) {
                        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BankMark(group.name, first)
                            Text(group.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text(group.currency, style = MaterialTheme.typography.labelSmall)
                            Icon(painterResource(if (open) R.drawable.ic_arrow_down else R.drawable.ic_arrow_right),
                                stringResource(if (open) R.string.settings_expanded else R.string.settings_collapsed),
                                Modifier.size(16.dp))
                        }
                    }
                    if (open) group.lines.map { it.account }.distinctBy { it.id }.forEach { account ->
                        if (account.name != group.name) Text(account.name, style = MaterialTheme.typography.labelLarge)
                        (account.methodChoices() + listOf(null)).forEach { key ->
                            val route = "${account.id}:$key"
                            val pinned = route in stars
                            val active = selectedId == account.id && key == method
                            val card = PaymentMethod.from(key) in listOf(PaymentMethod.CREDIT, PaymentMethod.RUPAY_UPI, PaymentMethod.DEBIT)
                            Surface(onClick = { choose(account.id, key) }, shape = MaterialTheme.shapes.medium,
                                color = when {
                                    active -> MaterialTheme.colorScheme.primaryContainer
                                    card -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                                }) {
                                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(painterResource(routeIcon(PaymentMethod.from(key))), null, Modifier.size(20.dp))
                                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                        if (card) Text(account.name, style = MaterialTheme.typography.labelSmall)
                                        Text(methodLabel(key), style = MaterialTheme.typography.bodyMedium)
                                    }
                                    if (active) Icon(painterResource(R.drawable.ic_apply), null, Modifier.size(16.dp))
                                    if (key != null) IconButton(onClick = { scope.launch { repository.toggleFavourite(route) } }) {
                                        Icon(painterResource(if (pinned) R.drawable.ic_favourite_on else R.drawable.ic_favourite_off),
                                            stringResource(if (pinned) R.string.unpin_route else R.string.pin_route))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}
