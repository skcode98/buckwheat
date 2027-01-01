package com.danilkinkin.buckwheat.wealth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import java.text.DateFormat
import java.time.YearMonth
import java.util.Date

internal class ArchiveDraft(val file: ArchiveFile) {
    var password by mutableStateOf("")
    var repeat by mutableStateOf("")
}

@Composable
internal fun ArchivePrompt(draft: ArchiveDraft, cancel: () -> Unit, proceed: (String) -> Unit) {
    val importing = draft.file.importing
    val password = draft.password
    val repeat = draft.repeat
    val label = stringResource(if (importing) R.string.wealth_import else R.string.wealth_export)
    AlertDialog(onDismissRequest = cancel, title = { Text(label, style = MaterialTheme.typography.titleLarge) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(if (importing) R.string.wealth_import_help else R.string.wealth_password_help))
            OutlinedTextField(password, { draft.password = it }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(), label = { Text(stringResource(R.string.wealth_password)) })
            if (!importing) OutlinedTextField(repeat, { draft.repeat = it }, singleLine = true,
                isError = repeat.isNotEmpty() && password != repeat,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(), label = { Text(stringResource(R.string.wealth_repeat)) })
            if (!importing && repeat.isNotEmpty() && password != repeat)
                Text(stringResource(R.string.wealth_mismatch), color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = {
        TextButton({ proceed(password) }, enabled = password.length >= 12 && (importing || repeat == password)) { Text(label) }
    }, dismissButton = { TextButton(cancel) { Text(stringResource(R.string.cancel)) } })
}

@Composable
internal fun HistoryPanel(book: Book, month: YearMonth, pickFile: (Boolean) -> Unit, confirm: (Change) -> Unit) {
    val enabled = !book.busy && month !in book.closed
    val history = book.history.filter { it.month == month }
    Panel(stringResource(R.string.wealth_history_month, month.toString())) {
        Text(stringResource(R.string.wealth_history_help))
        if (month in book.closed) Text(stringResource(R.string.wealth_closed), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (history.isEmpty()) Hint(R.string.wealth_no_data)
        OutlinedButton({ confirm(Change.Backup(month)) }, enabled = enabled && book.rows.any { it.month == month }) {
            Text(stringResource(R.string.wealth_backup))
        }
    }
    Panel(stringResource(R.string.wealth_files)) {
        Text(stringResource(R.string.wealth_file_help))
        HelpNote(R.string.wealth_storage_help)
        book.archiveStatus?.let {
            Text(stringResource(if (it) R.string.wealth_file_ok else R.string.wealth_file_error))
        }
        OutlinedButton({ pickFile(false) }, enabled = !book.busy && book.rows.isNotEmpty()) {
            Text(stringResource(R.string.wealth_export))
        }
        OutlinedButton({ pickFile(true) }, enabled = !book.busy && book.rows.isEmpty() &&
            book.history.isEmpty() && book.closed.isEmpty()) {
            Text(stringResource(R.string.wealth_import))
        }
    }
    history.sortedByDescending { it.backup }.forEach { point ->
        Panel(stringResource(when {
            point.backup -> R.string.wealth_local_backup
            point == history.firstOrNull { !it.backup } -> R.string.wealth_undo
            else -> R.string.wealth_previous
        })) {
            Text(stringResource(R.string.wealth_version,
                DateFormat.getDateTimeInstance().format(Date(point.timestamp)), point.count))
            TextButton({ confirm(Change.Restore(month, point.id)) }, enabled = enabled) {
                Text(stringResource(R.string.wealth_restore))
            }
        }
    }
}

@Composable
internal fun PaymentReview(item: Entry, household: List<Entry>, dismiss: () -> Unit, save: (Entry) -> Unit) {
    var principal by remember(item) { mutableStateOf<Long?>(null) }
    var keypad by remember { mutableStateOf(false) }
    val loan = item.group == Group.LOAN && item.statementDay == 0
    val valid = !loan || principal?.let { it <= minOf(item.balance, item.unpaid) } == true
    val paid = if (valid) item.settle(principal ?: 0L) else null
    AlertDialog(onDismissRequest = dismiss, title = { Text(item.name, style = MaterialTheme.typography.titleLarge) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Figure(R.string.wealth_payment_now, item.unpaid)
            if (item.statementDay > 0 && paid != null) Figure(R.string.wealth_outstanding, paid.balance)
            if (loan) {
                Text(stringResource(R.string.wealth_split_help))
                OutlinedButton({ keypad = true }) {
                    Text(principal?.let { money(it) } ?: stringResource(R.string.wealth_split))
                }
                if (principal != null && !valid) Text(stringResource(R.string.wealth_split_error),
                    color = MaterialTheme.colorScheme.error)
                if (paid != null) {
                    Figure(R.string.wealth_interest_fees, item.unpaid - (principal ?: 0))
                    Figure(R.string.wealth_outstanding, paid.balance)
                    if (item.months > 0) Text(stringResource(R.string.wealth_term, paid.months))
                }
            }
            if (item.group == Group.INVEST && paid != null) {
                Text(stringResource(R.string.wealth_deposit_help))
                Figure(R.string.wealth_basis, paid.basis)
                Figure(R.string.wealth_value, paid.balance)
            }
            if (paid != null) BalancePreview(household, item, paid)
            if (item.account == 0L) Text(stringResource(R.string.wealth_no_debit))
            Text(stringResource(R.string.wealth_mark_info))
        }
    }, confirmButton = {
        TextButton({ paid?.let(save) }, enabled = valid) { Text(stringResource(R.string.wealth_mark)) }
    }, dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } })
    if (keypad) AmountPad(R.string.wealth_split, principal ?: 0L, { keypad = false }) {
        principal = it
        keypad = false
    }
}
