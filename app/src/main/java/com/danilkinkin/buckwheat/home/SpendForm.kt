package com.danilkinkin.buckwheat.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.editor.category.categoryDisplayName
import com.danilkinkin.buckwheat.editor.dateTimeEdit.DatePickerDialog
import com.danilkinkin.buckwheat.settings.CategoriesManagementViewModel
import com.danilkinkin.buckwheat.settings.RevealAmounts
import com.danilkinkin.buckwheat.screenshotimport.SCREENSHOT_IMPORT_SHEET
import com.danilkinkin.buckwheat.util.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import javax.inject.Inject

internal fun formAmount(raw: String) = raw.trim().takeIf { it.lastOrNull()?.isDigit() == true }
    ?.let(::parsePositiveMoney)

@HiltViewModel
internal class SpendFormViewModel @Inject constructor(private val repository: SpendsRepository) : ViewModel() {
    var saving by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var saved by mutableStateOf(false)
        private set

    fun reset() {
        failed = false
        saved = false
    }

    fun submit(row: Transaction) {
        if (saving || saved) return
        saving = true
        failed = false
        viewModelScope.launch {
            // Form entries never consume a pending bill attachment from the classic editor.
            saved = try {
                val result = repository.addSpent(row)
                !result.blocked && !result.saveFailed
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            failed = !saved
            saving = false
            AppFeedback.play(if (saved) FeedbackEvent.SAVE_SUCCESS else FeedbackEvent.SAVE_BLOCKED)
        }
    }
}

@Composable
internal fun SpendForm(
    spends: SpendsViewModel,
    onClose: () -> Unit,
    model: SpendFormViewModel = hiltViewModel(),
    categories: CategoriesManagementViewModel = hiltViewModel(),
    appViewModel: AppViewModel = hiltViewModel(),
) {
    val currency by spends.currency.collectAsStateWithLifecycle()
    val choices by categories.allCategories.collectAsStateWithLifecycle()
    val multi by spends.multiAccountEnabled.collectAsStateWithLifecycle()
    val accounts by spends.accounts.collectAsStateWithLifecycle()
    val start by spends.startPeriodDate.collectAsStateWithLifecycle()
    var amount by rememberSaveable { mutableStateOf("") }
    var tag by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var account by rememberSaveable { mutableStateOf<Long?>(null) }
    var day by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var picker by remember { mutableStateOf(false) }
    val date = LocalDate.ofEpochDay(day)
    val value = formAmount(amount)
    val enabled = !model.saving && !model.saved
    fun close() {
        model.reset()
        onClose()
    }
    LaunchedEffect(model.saved) { if (model.saved) close() }
    BackHandler { if (enabled) close() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 580.dp).fillMaxSize()) {
                Text(
                    stringResource(R.string.dashboard_add),
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.headlineSmall,
                )
                if (NumberDisplayConfig.maskAmounts) {
                    Column(
                        Modifier.weight(1f).padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(stringResource(R.string.amounts_hidden), style = MaterialTheme.typography.bodyMedium)
                        RevealAmounts()
                    }
                } else {
                    Column(
                        Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val invalid = amount.isNotEmpty() && value == null
                        Surface(
                            shape = MaterialTheme.shapes.extraLarge,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = 1.dp,
                        ) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    stringResource(R.string.dashboard_amount, currency.value.orEmpty()),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedTextField(
                                    value = amount,
                                    onValueChange = { amount = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = enabled,
                                    placeholder = { Text("0") },
                                    textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                                    singleLine = true,
                                    isError = invalid,
                                    shape = MaterialTheme.shapes.large,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                )
                                if (invalid) Text(
                                    stringResource(R.string.dashboard_invalid),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        OutlinedTextField(
                            value = tag,
                            onValueChange = { tag = it },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = enabled,
                            label = { Text(stringResource(R.string.dashboard_tag)) },
                            singleLine = true,
                            shape = MaterialTheme.shapes.large,
                        )
                        FormChoice(
                            R.string.category_selector_title,
                            category?.let { categoryDisplayName(it) } ?: stringResource(R.string.category_auto),
                            enabled,
                        ) { dismiss ->
                            DropdownMenuItem(text = { Text(stringResource(R.string.category_auto)) },
                                onClick = { category = null; dismiss() })
                            choices.forEach { item ->
                                DropdownMenuItem(text = { Text(categoryDisplayName(item.name)) },
                                    onClick = { category = item.name; dismiss() })
                            }
                        }
                        if (multi) {
                            FormChoice(
                                R.string.dashboard_account,
                                accounts.find { it.id == account }?.name ?: stringResource(R.string.dashboard_default),
                                enabled,
                            ) { dismiss ->
                                accounts.forEach { item ->
                                    DropdownMenuItem(text = { Text(item.name) }, onClick = { account = item.id; dismiss() })
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { picker = true },
                            enabled = enabled,
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        ) {
                            Text(stringResource(R.string.dashboard_date), Modifier.weight(1f))
                            Text(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(date))
                        }
                        if (picker) DatePickerDialog(
                            initDate = date,
                            disableBeforeDate = start.toLocalDate(),
                            disableAfterDate = LocalDate.now(),
                            onClose = { picker = false },
                            onSelect = { day = it.toEpochDay(); picker = false },
                        )
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = enabled,
                            label = { Text(stringResource(R.string.dashboard_note)) },
                            minLines = 2,
                            maxLines = 5,
                            shape = MaterialTheme.shapes.large,
                        )
                        Surface(
                            onClick = { appViewModel.openSheet(PathState(SCREENSHOT_IMPORT_SHEET)) },
                            enabled = enabled,
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_receipt),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        stringResource(R.string.spend_form_attach_bill),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        stringResource(R.string.spend_form_attach_bill_hint),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    painterResource(R.drawable.ic_arrow_right),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        if (model.failed) Text(
                            stringResource(R.string.dashboard_failed),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = ::close,
                        enabled = enabled,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) {
                        Text(stringResource(R.string.cancel))
                    }
                    Button(
                        onClick = {
                            model.submit(
                                Transaction(
                                    TransactionType.SPENT,
                                    value ?: return@Button,
                                    if (date == LocalDate.now()) Date() else date.toDate(),
                                    comment = tag.trim(),
                                    note = note.trim().ifEmpty { null },
                                    category = category,
                                    accountId = if (multi) accounts.find { it.id == account }?.id else null,
                                )
                            )
                        },
                        enabled = enabled && value != null,
                        shape = MaterialTheme.shapes.large,
                        colors = ButtonDefaults.buttonColors(
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) {
                        if (model.saving) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        else Text(stringResource(R.string.dashboard_save))
                    }
                }
            }
        }
    }
}

@Composable
private fun FormChoice(label: Int, value: String, enabled: Boolean, items: @Composable (() -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { open = true },
            enabled = enabled,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            Text(stringResource(label), Modifier.weight(1f))
            Text(value, Modifier.widthIn(max = 160.dp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) { items { open = false } }
    }
}
