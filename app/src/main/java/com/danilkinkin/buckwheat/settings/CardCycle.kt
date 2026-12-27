package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.settingsDataStore
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private class CycleKeys(account: Account) {
    private val prefix = "card_${account.id}_${account.createdAt.time}"
    val statement = intPreferencesKey("${prefix}_statement")
    val due = intPreferencesKey("${prefix}_due")
    val alert = booleanPreferencesKey("${prefix}_alert")
}

private fun nextOccurrence(day: Int, from: LocalDate): LocalDate {
    fun YearMonth.onDay() = atDay(day.coerceAtMost(lengthOfMonth()))
    val month = YearMonth.from(from)
    return month.onDay().takeUnless { it < from } ?: month.plusMonths(1).onDay()
}

internal fun nextCardDue(account: Account, prefs: Preferences, today: LocalDate): LocalDate? =
    prefs[CycleKeys(account).due]?.takeIf { it in 1..31 }?.let { nextOccurrence(it, today) }

internal fun cardReminderDue(account: Account, prefs: Preferences, tomorrow: LocalDate): Boolean {
    val keys = CycleKeys(account)
    val day = prefs[keys.due]?.takeIf { it in 1..31 } ?: return false
    return prefs[keys.alert] == true && nextOccurrence(day, tomorrow) == tomorrow
}

@Composable
internal fun CardCycle(account: Account, balance: BigDecimal) {
    val state = AccountBalances.creditCardState(balance, account.creditLimit)
    val code = account.currencyCode
    Column(
        Modifier.fillMaxWidth().padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.card_outstanding, paymentAmount(state.outstanding, code)),
            style = MaterialTheme.typography.titleMedium)
        state.utilisation?.let { ratio ->
            val tint = if (ratio >= BigDecimal("0.80")) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary
            Text(stringResource(R.string.card_utilisation_percent, ratio.movePointRight(2).toBigInteger()),
                style = MaterialTheme.typography.labelLarge, color = tint)
            LinearProgressIndicator(progress = { ratio.toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(), color = tint)
            if (state.available.signum() < 0) {
                Text(stringResource(R.string.card_above_limit, paymentAmount(state.available.abs(), code)),
                    color = MaterialTheme.colorScheme.error)
            } else {
                Text(stringResource(R.string.account_card_available_of,
                    paymentAmount(state.available, code), paymentAmount(account.creditLimit, code)))
            }
        }
        if (state.overpaid) Text(stringResource(R.string.account_card_overpaid))
        if (!account.archived) {
            val store = LocalContext.current.settingsDataStore
            val prefs by store.data.collectAsState(initial = null)
            val scope = rememberCoroutineScope()
            val keys = remember(account.id, account.createdAt) { CycleKeys(account) }
            prefs?.let { saved ->
                val due = saved[keys.due] ?: 0
                CycleDay(R.string.card_statement_day, saved[keys.statement] ?: 0) { day ->
                    scope.launch { store.edit { it[keys.statement] = day } }
                }
                CycleDay(R.string.card_due_day, due) { day ->
                    scope.launch {
                        store.edit {
                            it[keys.due] = day
                            if (day == 0) it.remove(keys.alert)
                        }
                    }
                }
                if (due in 1..31) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.card_cycle_alert), Modifier.weight(1f))
                        Switch(saved[keys.alert] == true, { enabled ->
                            scope.launch { store.edit { it[keys.alert] = enabled } }
                        })
                    }
                }
                if (due > 0 || (saved[keys.statement] ?: 0) > 0) {
                    Text(stringResource(R.string.card_cycle_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun CycleDay(label: Int, day: Int, select: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val unset = stringResource(R.string.card_cycle_unset)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(label))
            if (day in 1..31) {
                val next = nextOccurrence(day, LocalDate.now())
                Text(stringResource(R.string.card_cycle_next,
                    next.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        Box {
            TextButton(onClick = { expanded = true }) {
                Text(if (day == 0) unset else stringResource(R.string.card_cycle_day, day))
            }
            DropdownMenu(expanded, { expanded = false }, Modifier.heightIn(max = 288.dp)) {
                for (candidate in 0..31) {
                    DropdownMenuItem(
                        text = { Text(if (candidate == 0) unset else stringResource(R.string.card_cycle_day, candidate)) },
                        onClick = { expanded = false; select(candidate) },
                    )
                }
            }
        }
    }
}
