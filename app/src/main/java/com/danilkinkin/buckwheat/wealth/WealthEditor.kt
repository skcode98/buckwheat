package com.danilkinkin.buckwheat.wealth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.keyboard.KeyboardButton
import com.danilkinkin.buckwheat.keyboard.KeyboardButtonType
import com.danilkinkin.buckwheat.ui.featureCardShape
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeParseException

private fun Group.fields() = buildList {
    if (this@fields != Group.ACCOUNT && this@fields != Group.GOAL) {
        add(R.string.wealth_plan)
        add(if (this@fields == Group.LOAN) R.string.wealth_emi else R.string.wealth_actual)
    }
    when (this@fields) {
        Group.INVEST -> { add(R.string.wealth_basis); add(R.string.wealth_value) }
        Group.LOAN -> { add(R.string.wealth_principal); add(R.string.wealth_outstanding) }
        Group.GOAL -> { add(R.string.wealth_target); add(R.string.wealth_progress) }
        Group.ACCOUNT -> { add(R.string.wealth_balance); add(R.string.wealth_reserve) }
        Group.INSURANCE -> add(R.string.wealth_cover)
        else -> Unit
    }
}

private fun Entry.amount(field: Int) = when (field) {
    R.string.wealth_plan -> plan
    R.string.wealth_actual, R.string.wealth_emi -> actual
    R.string.wealth_basis, R.string.wealth_principal, R.string.wealth_target, R.string.wealth_reserve -> basis
    else -> balance
}

private fun Entry.updated(field: Int, value: Long) = when (field) {
    R.string.wealth_plan -> copy(plan = value)
    R.string.wealth_actual, R.string.wealth_emi -> copy(actual = value)
    R.string.wealth_basis, R.string.wealth_principal, R.string.wealth_target, R.string.wealth_reserve -> copy(basis = value)
    else -> copy(balance = value)
}

@Composable
internal fun EntryCard(row: Entry, closed: Boolean, household: List<Entry>, edit: (Entry) -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable(enabled = !closed) { edit(row) },
        shape = featureCardShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row {
                Text(if (row.group == Group.ACCOUNT) row.accountLabel(household) else row.name,
                    Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (!closed) Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.wealth_edit))
            }
            if (row.owner.isNotBlank() && row.group != Group.ACCOUNT)
                Text(stringResource(R.string.wealth_member, row.owner))
            if (row.account != 0L) {
                Text(household.filter { it.group == Group.ACCOUNT && row.references(it.series) }
                    .sortedBy { it.series != row.account }.joinToString(" → ") { it.accountLabel(household) })
            }
            row.group.fields().forEach { field ->
                Row {
                    Text(stringResource(field), Modifier.weight(1f))
                    Text(money(row.amount(field)), style = MaterialTheme.typography.titleMedium)
                }
            }
            if (row.basis > 0) when (row.group) {
                Group.INVEST -> Text(stringResource(R.string.wealth_gain, money(row.balance - row.basis)))
                Group.GOAL, Group.LOAN -> {
                    val done = if (row.group == Group.LOAN) row.basis - row.balance else row.balance
                    if (row.group == Group.LOAN) Text(stringResource(R.string.wealth_paid, money(done)))
                    LinearProgressIndicator(progress = { (done.toFloat() / row.basis).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth())
                }
                else -> Unit
            }
            if (row.months > 0) Text(stringResource(R.string.wealth_term, row.months))
            row.due?.let { Text(stringResource(R.string.wealth_due_label, it.toString())) }
            if (row.statementDay > 0) Text(stringResource(R.string.wealth_cycle,
                row.cycleStart.toString(), row.statementDate.toString()))
            row.end?.let { Text(stringResource(R.string.wealth_end_label, it.toString())) }
            if (row.group == Group.ACCOUNT) {
                val linked = household.filter { it.references(row.series) }
                if (linked.isNotEmpty()) {
                    HorizontalDivider()
                    Text(stringResource(R.string.wealth_linked), style = MaterialTheme.typography.labelLarge)
                    linked.forEach { item ->
                        TextRow(Modifier.clickable(enabled = !closed) { edit(item) }, iconInset = false,
                            text = item.name, endCaption = money(item.effect(row.series)))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ColumnScope.EntryEditor(
    initial: Entry, household: List<Entry>, busy: Boolean, save: (Entry) -> Unit, remove: () -> Unit, existing: List<Entry> = household
) {
    val group = initial.group
    val focus = LocalFocusManager.current
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var owner by rememberSaveable { mutableStateOf(initial.owner) }
    var day by rememberSaveable { mutableStateOf(initial.day.takeIf { it > 0 }?.toString().orEmpty()) }
    var term by rememberSaveable { mutableStateOf(initial.months.takeIf { it > 0 }?.toString().orEmpty()) }
    var statement by rememberSaveable { mutableStateOf(initial.statementDay.takeIf { it > 0 }?.toString().orEmpty()) }
    var end by rememberSaveable { mutableStateOf(initial.end?.toString().orEmpty()) }
    var amounts by rememberSaveable { mutableStateOf(longArrayOf(initial.plan, initial.actual, initial.basis, initial.balance)) }
    var active by rememberSaveable { mutableStateOf<Int?>(null) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var account by rememberSaveable { mutableLongStateOf(initial.account) }
    var destination by rememberSaveable { mutableLongStateOf(initial.destination) }
    val accounts = household.filter { it.group == Group.ACCOUNT }
    val linked = group == Group.ACCOUNT && household.any { it.references(initial.series) }
    val date = try { LocalDate.parse(end) } catch (_: DateTimeParseException) { null }
    val row = initial.copy(name = name.trim(), owner = owner.trim(), plan = amounts[0], actual = amounts[1],
        basis = amounts[2], balance = amounts[3], day = day.toIntOrNull() ?: 0,
        months = if (statement.isEmpty()) term.toIntOrNull() ?: 0 else 0,
        end = date, account = account, destination = destination,
        statementDay = statement.toIntOrNull() ?: 0)
    val linksValid = row.validLinks(accounts.map { it.series }.toSet())
    val valid = row.name.isNotEmpty() && (amounts.any { it > 0 } || group == Group.ACCOUNT) &&
        (day.isEmpty() || row.day in 1..31) && (end.isEmpty() || date != null) &&
        (statement.isEmpty() || row.statementDay > 0) && row.validStatement()
    var dupConfirm by remember { mutableStateOf<List<Entry>?>(null) }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.wealth_edit) + " \u00B7 " + row.month.toString(),
            style = MaterialTheme.typography.titleMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            stringArrayResource(R.array.wealth_examples)[group.ordinal].split('|').forEach { suggestion ->
                FilterChip(name == suggestion, { name = suggestion }, label = { Text(suggestion) })
            }
        }
        OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.wealth_name)) })
        Text(stringResource(R.string.wealth_edit), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Surface(shape = featureCardShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(vertical = 4.dp)) {
                group.fields().forEachIndexed { index, field ->
                    TextRow(
                        Modifier.clickable { focus.clearFocus(); active = field },
                        iconInset = false,
                        text = stringResource(field),
                        endCaption = money(row.amount(field)),
                    )
                    if (index != group.fields().lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            }
        }
        if (group.canLink && accounts.isNotEmpty()) {
            AccountChoice(if (group == Group.INCOME) R.string.wealth_into else R.string.wealth_from,
                accounts, account) {
                account = it
                if (it == 0L || it == destination) destination = 0L
            }
            if (group == Group.TRANSFER && account != 0L) {
                AccountChoice(R.string.wealth_into, accounts, destination, exclude = account) { destination = it }
                if (!linksValid) Text(stringResource(R.string.wealth_other_account), color = MaterialTheme.colorScheme.error)
            }
            if (linksValid) BalancePreview(household, initial, row)
        }
        val help = when (group) {
            Group.ACCOUNT -> R.string.wealth_account_help
            Group.SAVING -> R.string.wealth_saving_hint
            Group.GOAL -> R.string.wealth_goal_hint
            Group.TRANSFER -> R.string.wealth_transfer_hint
            else -> null
        }
        if (help != null) Text(stringResource(help), style = MaterialTheme.typography.bodySmall)
        if (group.canLink && account == 0L && initial.account == 0L)
            Text(stringResource(R.string.wealth_no_debit), style = MaterialTheme.typography.bodySmall)
        if (group != Group.ACCOUNT && group != Group.GOAL) {
            NumberField(day, if (group == Group.INCOME) R.string.wealth_salary_day else R.string.wealth_due) { day = it.take(2) }
        }
        if (group == Group.LOAN) {
            NumberField(statement, R.string.wealth_statement) { statement = it.take(2) }
            if (statement.isEmpty()) NumberField(term, R.string.wealth_months) { term = it.take(4) }
            else {
                Text(stringResource(R.string.wealth_card_help))
                if (row.statementDay > 0 && row.validStatement()) Text(stringResource(R.string.wealth_cycle,
                    row.cycleStart.toString(), row.statementDate.toString()))
            }
        }
        if (group in listOf(Group.LOAN, Group.GOAL, Group.INSURANCE, Group.INVEST, Group.ACCOUNT)) {
            OutlinedTextField(end, { end = it.take(10) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.wealth_end)) })
            if (attempted && end.isNotEmpty() && date == null)
                Text(stringResource(R.string.wealth_date_error), color = MaterialTheme.colorScheme.error)
        }
        OutlinedTextField(owner, { owner = it.take(48) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.wealth_owner)) })
        if (linked) Text(stringResource(R.string.wealth_unlink_first))
        else if (initial.id != 0L) TextButton(remove, enabled = !busy) {
            Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
        }
    }
    if (attempted && !valid) Text(stringResource(when {
        group == Group.LOAN && row.unpaid > row.balance -> R.string.wealth_loan_error
        statement.isNotEmpty() && (row.statementDay !in 1..31 || row.day !in 1..31) -> R.string.wealth_cycle_error
        else -> R.string.wealth_invalid
    }), Modifier.padding(horizontal = 20.dp),
        color = MaterialTheme.colorScheme.error)
    Surface(tonalElevation = 2.dp, shadowElevation = 1.dp) {
        Button({
            attempted = true
            if (!valid) return@Button
            val dups = duplicates(row, existing)
            if (dups.isNotEmpty() && dupConfirm == null) { dupConfirm = dups; return@Button }
            save(row)
        }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp).heightIn(min = 56.dp),
            enabled = !busy && linksValid) { Text(stringResource(R.string.wealth_save)) }
    }
    dupConfirm?.let { dups ->
        AlertDialog(onDismissRequest = { dupConfirm = null },
            title = { Text(stringResource(R.string.wealth_duplicate_confirm_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.wealth_duplicate_confirm_msg))
                    Text(stringResource(R.string.wealth_duplicate_confirm_existing))
                    dups.forEach { d ->
                        Text("${d.name} · ${d.month} · ${money(if (d.group == Group.ACCOUNT || d.group == Group.GOAL) d.balance else d.actual)}")
                    }
                }
            },
            confirmButton = { TextButton({ dupConfirm = null; save(row) }) { Text(stringResource(R.string.wealth_duplicate_confirm_save_anyway)) } },
            dismissButton = { TextButton({ dupConfirm = null }) { Text(stringResource(R.string.wealth_duplicate_confirm_cancel)) } })
    }
    active?.let { field ->
        AmountPad(field, row.amount(field), { active = null }) { value ->
            val changed = if (field == R.string.wealth_actual && group == Group.INVEST &&
                initial.id == 0L && row.balance == row.actual && row.basis == row.actual) {
                row.copy(actual = value, balance = value, basis = value)
            } else row.updated(field, value)
            amounts = longArrayOf(changed.plan, changed.actual, changed.basis, changed.balance)
            active = null
        }
    }
}

private fun Entry.accountLabel(rows: List<Entry>): String {
    val matches = rows.filter { it.group == Group.ACCOUNT && it.name == name && it.owner == owner }
    val label = if (matches.size > 1) "$name (${1 + matches.count { it.series < series }})" else name
    return listOf(label, owner).filter { it.isNotBlank() }.joinToString(" · ")
}

@Composable
private fun AccountChoice(title: Int, accounts: List<Entry>, selected: Long, exclude: Long = 0L, pick: (Long) -> Unit) {
    Text(stringResource(title), style = MaterialTheme.typography.labelLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (exclude == 0L) FilterChip(selected == 0L, { pick(0) }, label = { Text(stringResource(R.string.wealth_manual)) })
        accounts.filter { it.series != exclude }.forEach {
            FilterChip(selected == it.series, { pick(it.series) }, label = { Text(it.accountLabel(accounts)) })
        }
    }
}

@Composable
internal fun BalancePreview(household: List<Entry>, before: Entry?, after: Entry?) {
    val accounts = household.filter { it.group == Group.ACCOUNT }
    val changes = balanceChanges(accounts, before, after)
    if (changes.isEmpty()) return
    Text(stringResource(R.string.wealth_preview), style = MaterialTheme.typography.labelLarge)
    changes.forEach { updated ->
        val current = accounts.single { it.id == updated.id }
        Text(stringResource(R.string.wealth_adjustment, current.accountLabel(accounts), money(current.balance),
            money(updated.balance)), color = if (updated.balance < 0) MaterialTheme.colorScheme.error else LocalContentColor.current)
    }
}

@Composable
private fun NumberField(value: String, label: Int, update: (String) -> Unit) {
    OutlinedTextField(value, { update(it.filter { ch -> ch in '0'..'9' }) }, Modifier.fillMaxWidth(),
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        label = { Text(stringResource(label)) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AmountPad(field: Int, amount: Long, dismiss: () -> Unit, done: (Long) -> Unit) {
    var input by rememberSaveable {
        mutableStateOf(if (amount == 0L) "" else BigDecimal.valueOf(amount, 2).abs().stripTrailingZeros().toPlainString())
    }
    var negative by rememberSaveable { mutableStateOf(amount < 0) }
    androidx.compose.ui.window.Dialog(onDismissRequest = dismiss) {
        Surface(shape = featureCardShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 6.dp) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(field), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.wealth_amount, (if (negative) "-" else "") + input.ifEmpty { "0" }),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                )
                if (field == R.string.wealth_balance) {
                    FilterChip(negative, { negative = !negative }, label = { Text(stringResource(R.string.wealth_negative)) })
                }
                listOf("123", "456", "789", ".0<").forEach { keys ->
                    Row(Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        keys.forEach { key ->
                            if (key == '<') KeyboardButton(Modifier.weight(1f), KeyboardButtonType.DELETE,
                                icon = painterResource(R.drawable.ic_backspace), contentDescription = stringResource(R.string.wealth_erase),
                                onClick = { input = input.dropLast(1) }, onLongClick = { input = "" })
                            else KeyboardButton(Modifier.weight(1f), KeyboardButtonType.DEFAULT, text = key.toString(),
                                onClick = {
                                    val next = if (input.isEmpty() && key == '.') "0." else input + key
                                    if (paise(next) != null) input = next
                                })
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = dismiss, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.cancel)) }
                    Button({ done((paise(input) ?: 0L) * if (negative) -1L else 1L) }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.wealth_done))
                    }
                }
            }
        }
    }
}
