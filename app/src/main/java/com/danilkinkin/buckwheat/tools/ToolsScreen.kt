package com.danilkinkin.buckwheat.tools

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

@Composable
fun ToolsScreen(
    spends: SpendsViewModel,
    app: AppViewModel,
    onClose: () -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.tools_tools_title), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.tools_tools_subtitle), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onClose) { Text(stringResource(R.string.tools_close)) }
            }
            PeriodCycleSection()
            HorizontalDivider()
            AssociatedTitlesSection()
            HorizontalDivider()
            AnchorTemplateSection()
            HorizontalDivider()
            BudgetFiltersSection()
            HorizontalDivider()
            CsvWizardSection(spends, app)
            HorizontalDivider()
            BillSplitterSection()
            HorizontalDivider()
            ExtrasSection()
            HorizontalDivider()
            AutomationSection(spends, app)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionTitle(title: Int, hint: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    Text(stringResource(hint), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PeriodCycleSection() {
    var cycle by rememberSaveable { mutableStateOf(PeriodCycleConfig()) }
    SectionTitle(R.string.tools_section_period, R.string.tools_period_hint)
    PeriodCyclePicker(value = cycle, onChange = { cycle = it })
}

@Composable
private fun AssociatedTitlesSection() {
    val context = LocalContext.current
    var entries by remember { mutableStateOf(ToolsStore.titles(context)) }
    var title by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }
    var exact by rememberSaveable { mutableStateOf(false) }
    var test by rememberSaveable { mutableStateOf("") }
    SectionTitle(R.string.tools_section_titles, R.string.tools_titles_hint)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.tools_title_label)) },
            modifier = Modifier.weight(1f), singleLine = true)
        OutlinedTextField(category, { category = it }, label = { Text(stringResource(R.string.tools_category_label)) },
            modifier = Modifier.weight(1f), singleLine = true)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = exact, onCheckedChange = { exact = it })
        Text(stringResource(R.string.tools_exact_match), Modifier.weight(1f))
        Button(
            onClick = {
                if (title.isNotBlank() && category.isNotBlank()) {
                    entries = upsertAssociatedTitle(entries, title, category, exact)
                    ToolsStore.setTitles(context, entries)
                    title = ""; category = ""
                }
            },
            enabled = title.isNotBlank() && category.isNotBlank(),
        ) { Text(stringResource(R.string.tools_save_rule)) }
    }
    OutlinedTextField(test, { test = it }, label = { Text(stringResource(R.string.tools_test_title)) },
        modifier = Modifier.fillMaxWidth(), singleLine = true)
    if (test.isNotBlank()) {
        val match = matchAssociatedTitle(entries, test)
        val suggestions = associatedTitleSuggestions(entries, test)
        Text(
            text = match?.let { stringResource(R.string.tools_match_result, "${it.title} → ${it.category}") }
                ?: if (suggestions.isEmpty()) stringResource(R.string.tools_no_match)
                else stringResource(
                    R.string.tools_suggestions,
                    suggestions.joinToString { "${it.title} → ${it.category}" },
                ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    entries.forEach { item ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("${item.title} → ${item.category}" + if (item.exactMatch) " (exact)" else "",
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = {
                entries = removeAssociatedTitle(entries, item.title, item.category)
                ToolsStore.setTitles(context, entries)
            }) { Text(stringResource(R.string.tools_remove)) }
        }
    }
}

@Composable
private fun AnchorTemplateSection() {
    val context = LocalContext.current
    var templates by remember { mutableStateOf(ToolsStore.templates(context)) }
    var name by rememberSaveable { mutableStateOf("") }
    var contains by rememberSaveable { mutableStateOf("") }
    var titleBefore by rememberSaveable { mutableStateOf("") }
    var titleAfter by rememberSaveable { mutableStateOf("") }
    var amountBefore by rememberSaveable { mutableStateOf("") }
    var amountAfter by rememberSaveable { mutableStateOf("") }
    var ignore by rememberSaveable { mutableStateOf(false) }
    var sample by rememberSaveable { mutableStateOf("") }
    val draft = AnchorTemplate(name, contains, titleBefore, titleAfter, amountBefore, amountAfter,
        ignore = ignore)
    val errors = draft.validationErrors()
    val preview = remember(draft, sample) { previewAnchorTemplate(draft, sample) }
    SectionTitle(R.string.tools_section_templates, R.string.tools_templates_hint)
    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.tools_template_name)) },
        modifier = Modifier.fillMaxWidth(), singleLine = true)
    OutlinedTextField(contains, { contains = it }, label = { Text(stringResource(R.string.tools_template_contains)) },
        modifier = Modifier.fillMaxWidth(), singleLine = true)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(titleBefore, { titleBefore = it },
            label = { Text(stringResource(R.string.tools_title_before)) }, modifier = Modifier.weight(1f), singleLine = true)
        OutlinedTextField(titleAfter, { titleAfter = it },
            label = { Text(stringResource(R.string.tools_title_after)) }, modifier = Modifier.weight(1f), singleLine = true)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(amountBefore, { amountBefore = it },
            label = { Text(stringResource(R.string.tools_amount_before)) }, modifier = Modifier.weight(1f), singleLine = true)
        OutlinedTextField(amountAfter, { amountAfter = it },
            label = { Text(stringResource(R.string.tools_amount_after)) }, modifier = Modifier.weight(1f), singleLine = true)
    }
    OutlinedTextField(sample, { sample = it }, label = { Text(stringResource(R.string.tools_sample_message)) },
        modifier = Modifier.fillMaxWidth())
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = ignore, onCheckedChange = { ignore = it })
        Text(stringResource(R.string.tools_ignore_template), Modifier.weight(1f))
    }
    if (preview.matches) {
        Text(
            stringResource(R.string.tools_preview_result,
                preview.title ?: "—", preview.amount?.toPlainString() ?: "—"),
            style = MaterialTheme.typography.bodyMedium,
            color = if (preview.nonEmpty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
    } else if (sample.isNotBlank()) {
        Text(stringResource(R.string.tools_no_match), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
    }
    if (name.isNotBlank() && errors.isNotEmpty()) {
        Text(errors.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
    }
    Button(
        onClick = {
            templates = templates + draft.copy(name = name.trim())
            ToolsStore.setTemplates(context, templates)
            name = ""
        },
        enabled = errors.isEmpty(),
    ) { Text(stringResource(R.string.tools_save_template)) }
    templates.forEach { t ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t.name + if (t.ignore) " (ignored)" else "", Modifier.weight(1f))
            TextButton(onClick = {
                templates = templates - t
                ToolsStore.setTemplates(context, templates)
            }) { Text(stringResource(R.string.tools_remove)) }
        }
    }
}

@Composable
private fun BudgetFiltersSection() {
    val context = LocalContext.current
    var filters by remember { mutableStateOf(ToolsStore.budgetFilters(context)) }
    SectionTitle(R.string.tools_section_filters, R.string.tools_filters_hint)
    InfoCallout(text = stringResource(R.string.tools_filters_hint))
    ToggleRow(stringResource(R.string.tools_include_income), filters.includeIncome) {
        filters = filters.copy(includeIncome = it)
    }
    ToggleRow(stringResource(R.string.tools_include_debt), filters.includeDebtCredit) {
        filters = filters.copy(includeDebtCredit = it)
    }
    ToggleRow(stringResource(R.string.tools_include_transfers), filters.includeTransfers) {
        filters = filters.copy(includeTransfers = it)
    }
    ToggleRow(stringResource(R.string.tools_added_only), filters.addedOnly) {
        filters = filters.copy(addedOnly = it)
    }
    var included by rememberSaveable { mutableStateOf(filters.includedCategories.joinToString(", ")) }
    var excluded by rememberSaveable { mutableStateOf(filters.excludedCategories.joinToString(", ")) }
    OutlinedTextField(included, { included = it },
        label = { Text(stringResource(R.string.tools_included_categories)) },
        modifier = Modifier.fillMaxWidth(), singleLine = true)
    OutlinedTextField(excluded, { excluded = it },
        label = { Text(stringResource(R.string.tools_excluded_categories)) },
        modifier = Modifier.fillMaxWidth(), singleLine = true)
    Button(onClick = {
        val next = filters.copy(
            includedCategories = included.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
            excludedCategories = excluded.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
        )
        filters = next
        ToolsStore.setBudgetFilters(context, next)
    }) { Text(stringResource(R.string.tools_save_filters)) }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun CsvWizardSection(spends: SpendsViewModel, app: AppViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var raw by rememberSaveable { mutableStateOf("") }
    var fileName by rememberSaveable { mutableStateOf("") }
    var mapping by remember { mutableStateOf(CsvColumnMapping()) }
    var parsed by remember { mutableStateOf<CsvTable?>(null) }
    val sampleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                            it.write(sampleCsvTemplate())
                        } ?: error("No output stream")
                    }.isSuccess
                }
                app.showSnackbar(
                    context.getString(
                        if (saved) R.string.tools_csv_sample_saved else R.string.tools_csv_sample_failed
                    )
                )
            }
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                if (text != null) {
                    raw = text
                    fileName = uri.lastPathSegment.orEmpty()
                    val table = parseCsvTable(text)
                    parsed = table
                    val auto = autoDetectCsvMapping(table)
                    mapping = auto.copy(dateFormat = detectCsvDateFormat(table.rows.mapNotNull {
                        it.getOrNull(auto.dateColumn)
                    }))
                }
            }
        }
    }
    val table = remember(raw) { raw.takeIf { it.isNotBlank() }?.let(::parseCsvTable) }
    LaunchedEffect(table) {
        if (table != null && parsed != table) {
            parsed = table
            val auto = autoDetectCsvMapping(table)
            mapping = auto.copy(dateFormat = detectCsvDateFormat(table.rows.mapNotNull { it.getOrNull(auto.dateColumn) }))
        }
    }
    val result = remember(table, mapping) {
        table?.let { buildCsvImportRows(it, mapping) } ?: CsvImportResult(emptyList(), emptyList())
    }
    SectionTitle(R.string.tools_section_csv, R.string.tools_csv_hint)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { launcher.launch(arrayOf("text/csv", "text/*", "*/*")) }) {
            Text(stringResource(R.string.statement_import_title))
        }
        OutlinedButton(onClick = {
            raw = sampleCsvTemplate()
            fileName = "sample.csv"
            sampleLauncher.launch("buckwheat-sample.csv")
        }) {
            Text(stringResource(R.string.tools_csv_sample_download))
        }
    }
    if (fileName.isNotBlank()) {
        Text(fileName, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    OutlinedTextField(raw, { raw = it }, label = { Text(stringResource(R.string.tools_csv_sample)) },
        modifier = Modifier.fillMaxWidth(), minLines = 3)
    if (table != null && table.headers.isNotEmpty()) {
        ColumnHeaderRow(stringResource(R.string.tools_csv_date), mapping.dateColumn, table.headers.size) {
            mapping = mapping.copy(dateColumn = it)
        }
        ColumnHeaderRow(stringResource(R.string.tools_csv_amount), mapping.amountColumn, table.headers.size) {
            mapping = mapping.copy(amountColumn = it)
        }
        ColumnHeaderRow(stringResource(R.string.tools_csv_comment), mapping.commentColumn, table.headers.size) {
            mapping = mapping.copy(commentColumn = it)
        }
        ColumnHeaderRow(stringResource(R.string.tools_csv_category), mapping.categoryColumn, table.headers.size) {
            mapping = mapping.copy(categoryColumn = it)
        }
        ColumnHeaderRow(stringResource(R.string.tools_csv_type), mapping.typeColumn, table.headers.size) {
            mapping = mapping.copy(typeColumn = it)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.tools_csv_date_format), Modifier.align(Alignment.CenterVertically))
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (fmt in CsvDateFormat.entries) {
                    TextButton(onClick = { mapping = mapping.copy(dateFormat = fmt) }) {
                        Text(
                            if (fmt == CsvDateFormat.AUTO) stringResource(R.string.tools_csv_auto) else fmt.name,
                            fontWeight = if (mapping.dateFormat == fmt) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
        ToggleRow(stringResource(R.string.tools_csv_decimal_comma), mapping.decimalComma) {
            mapping = mapping.copy(decimalComma = it)
        }
        val errorLabels = mapping.errors()
        if (errorLabels.isNotEmpty()) {
            Text(errorLabels.joinToString(" · "), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
        InfoCallout(text = stringResource(R.string.tools_csv_preview))
        Text(
            stringResource(R.string.tools_csv_rows_ready, result.rows.size, result.issues.size),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
        )
        result.rows.take(5).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(row.date.toString(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Text((if (row.isIncome) "+" else "-") + row.amount.toPlainString(),
                    style = MaterialTheme.typography.bodySmall)
                Text(row.comment.ifBlank { row.category.orEmpty() }.take(24),
                    Modifier.weight(1.2f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
        }
        val ready = errorLabels.isEmpty() && result.rows.isNotEmpty()
        Button(
            enabled = ready,
            onClick = {
                val txs = result.rows.map { row ->
                    Transaction(
                        type = if (row.isIncome) TransactionType.INCOME else TransactionType.SPENT,
                        value = row.amount,
                        date = Date.from(row.date.atStartOfDay(ZoneId.systemDefault()).toInstant()),
                        comment = row.comment,
                        category = row.category,
                    )
                }
                spends.importTransactions(txs) { res ->
                    if (res.isSuccess) {
                        val count = res.getOrDefault(0)
                        app.showSnackbar(context.getString(R.string.tools_csv_imported, count))
                    } else app.showSnackbar(context.getString(R.string.tools_csv_failed))
                }
            },
        ) { Text(stringResource(R.string.tools_csv_import, result.rows.size)) }
    }
}

@Composable
private fun ColumnHeaderRow(label: String, selected: Int, count: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { onSelect(-1) }) {
                Text(stringResource(R.string.tools_csv_none),
                    fontWeight = if (selected == -1) FontWeight.Bold else FontWeight.Normal)
            }
            for (i in 0 until count) {
                TextButton(onClick = { onSelect(i) }) {
                    Text("${i + 1}", fontWeight = if (selected == i) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun BillSplitterSection() {
    val context = LocalContext.current
    var people by remember { mutableStateOf(ToolsStore.billPeople(context)) }
    var items by remember { mutableStateOf(ToolsStore.billItems(context)) }
    var personName by rememberSaveable { mutableStateOf("") }
    var personPercent by rememberSaveable { mutableStateOf("") }
    var itemName by rememberSaveable { mutableStateOf("") }
    var itemCost by rememberSaveable { mutableStateOf("") }
    var itemEven by rememberSaveable { mutableStateOf(true) }
    var itemMultiplier by rememberSaveable { mutableStateOf("") }
    val result = computeBillSplit(people, items)
    val plan = settleBill(result.personTotals)
    SectionTitle(R.string.tools_section_splitter, R.string.tools_splitter_hint)
    InfoCallout(text = stringResource(R.string.tools_splitter_hint))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(personName, { personName = it },
            label = { Text(stringResource(R.string.tools_person_name)) },
            modifier = Modifier.weight(1.3f), singleLine = true)
        OutlinedTextField(personPercent, { personPercent = it },
            label = { Text(stringResource(R.string.tools_person_percent)) },
            modifier = Modifier.weight(1f), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
    }
    Button(
        enabled = personName.isNotBlank(),
        onClick = {
            val next = people + SplitPerson("p${System.nanoTime()}", personName.trim(),
                personPercent.trim().takeIf { it.isNotEmpty() }?.toBigDecimalOrNull())
            people = next; ToolsStore.setBillPeople(context, next)
            personName = ""; personPercent = ""
        },
    ) { Text(stringResource(R.string.tools_add_person)) }
    people.forEach { person ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text((person.name + (person.percent?.let { " ($it%)" } ?: "")) + "  " +
                formatSplit(result.personTotals[person.id] ?: BigDecimal.ZERO),
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = {
                val next = people - person
                people = next; ToolsStore.setBillPeople(context, next)
            }) { Text(stringResource(R.string.tools_remove)) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(itemName, { itemName = it },
            label = { Text(stringResource(R.string.tools_item_name)) },
            modifier = Modifier.weight(1.3f), singleLine = true)
        OutlinedTextField(itemCost, { itemCost = it },
            label = { Text(stringResource(R.string.tools_item_cost)) },
            modifier = Modifier.weight(1f), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = itemEven, onCheckedChange = { itemEven = it })
        Text(stringResource(R.string.tools_even_split), Modifier.weight(1f))
        OutlinedTextField(itemMultiplier, { itemMultiplier = it }, label = { Text(stringResource(R.string.tools_multiplier)) },
            modifier = Modifier.width(130.dp), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
    }
    Button(
        enabled = itemName.isNotBlank() && itemCost.trim().toBigDecimalOrNull() != null,
        onClick = {
            val next = items + BillItem(
                id = "i${System.nanoTime()}", name = itemName.trim(),
                cost = itemCost.trim().toBigDecimalOrNull() ?: BigDecimal.ZERO,
                evenSplit = itemEven,
                multiplier = itemMultiplier.trim().takeIf { it.isNotEmpty() }?.toBigDecimalOrNull(),
            )
            items = next; ToolsStore.setBillItems(context, next)
            itemName = ""; itemCost = ""; itemMultiplier = ""
        },
    ) { Text(stringResource(R.string.tools_add_item)) }
    items.forEach { item ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${item.name}  ${formatSplit(item.cost)}" + if (!item.evenSplit) " (custom)" else "" +
                (item.multiplier?.let { " ×$it" } ?: ""), Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = {
                val next = items - item
                items = next; ToolsStore.setBillItems(context, next)
            }) { Text(stringResource(R.string.tools_remove)) }
        }
    }
    if (result.unassigned > BigDecimal.ZERO) {
        Text(stringResource(R.string.tools_split_unassigned, formatSplit(result.unassigned)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    if (plan.isNotEmpty()) {
        Text(stringResource(R.string.tools_split_settle), style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold)
        plan.forEach { (from, to, amount) ->
            val fromName = people.firstOrNull { it.id == from }?.name ?: from
            val toName = people.firstOrNull { it.id == to }?.name ?: to
            Text(stringResource(R.string.tools_split_pays, fromName, toName, formatSplit(amount)),
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun formatSplit(value: BigDecimal): String =
    value.setScale(2, RoundingMode.HALF_UP).toPlainString()

@Composable
private fun ExtrasSection() {
    val (extras, save) = rememberToolsExtras()
    var numberFormat by remember(extras) { mutableStateOf(extras.customNumberFormat) }
    SectionTitle(R.string.tools_section_extras, R.string.tools_section_extras)
    OutlinedTextField(numberFormat, { numberFormat = it },
        label = { Text(stringResource(R.string.tools_extras_number_format)) },
        modifier = Modifier.fillMaxWidth(), singleLine = true)
    Button(onClick = { save(extras.copy(customNumberFormat = numberFormat)) }) {
        Text(stringResource(R.string.tools_save))
    }
    ToggleRow(stringResource(R.string.tools_extras_keypad), extras.keypadLayout == KeypadLayout.LAYOUT_789) {
        save(extras.copy(keypadLayout = if (it) KeypadLayout.LAYOUT_789 else KeypadLayout.LAYOUT_123))
    }
    ToggleRow(stringResource(R.string.tools_extras_extra_zero), extras.extraZeroButton) {
        save(extras.copy(extraZeroButton = it))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tools_extras_percent_precision), Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (precision in 0..2) {
                OutlinedButton(onClick = { save(extras.copy(percentPrecision = precision)) }) {
                    Text(if (extras.percentPrecision == precision) "[$precision]" else "$precision")
                }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tools_extras_first_day), Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (day in 1..7) {
                OutlinedButton(onClick = { save(extras.copy(firstDayOfWeek = day)) }) {
                    Text(if (extras.firstDayOfWeek == day) "[$day]" else "$day")
                }
            }
        }
    }
    ToggleRow(stringResource(R.string.tools_extras_24h), extras.use24Hour) {
        save(extras.copy(use24Hour = it))
    }
    ToggleRow(stringResource(R.string.tools_extras_haptics), extras.haptics) {
        save(extras.copy(haptics = it))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tools_extras_animation), Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (mode in AnimationMode.entries) {
                OutlinedButton(onClick = { save(extras.copy(animationMode = mode)) }) {
                    Text(if (extras.animationMode == mode) "[${mode.name}]" else mode.name.lowercase())
                }
            }
        }
    }
    ToggleRow(stringResource(R.string.tools_extras_battery_saver), extras.batterySaverSkipAnimations) {
        save(extras.copy(batterySaverSkipAnimations = it))
    }
    ToggleRow(stringResource(R.string.tools_extras_contrast), extras.textContrast == TextContrast.HIGH) {
        save(extras.copy(textContrast = if (it) TextContrast.HIGH else TextContrast.DEFAULT))
    }
}

@Composable
private fun AutomationSection(spends: SpendsViewModel, app: AppViewModel) {
    val context = LocalContext.current
    var input by rememberSaveable { mutableStateOf("") }
    var draft by remember { mutableStateOf<AutomationDraft?>(null) }
    SectionTitle(R.string.tools_section_automation, R.string.tools_automation_hint)
    InfoCallout(text = stringResource(R.string.tools_automation_hint))
    OutlinedTextField(input, { input = it },
        label = { Text(stringResource(R.string.tools_automation_input)) },
        modifier = Modifier.fillMaxWidth(), minLines = 2)
    OutlinedButton(
        enabled = input.isNotBlank(),
        onClick = {
            val parsed = parseAutomationInput(input)
            draft = parsed
            ToolsStore.setAutomationDraft(context, parsed)
        },
    ) { Text(stringResource(R.string.tools_automation_parse)) }
    draft?.let { d ->
        var amount by remember(d) { mutableStateOf(d.amount?.toPlainString().orEmpty()) }
        var title by remember(d) { mutableStateOf(d.title) }
        var note by remember(d) { mutableStateOf(d.note) }
        var category by remember(d) { mutableStateOf(d.category.orEmpty()) }
        if (!d.isValid) {
            Text(stringResource(R.string.tools_automation_invalid), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
        OutlinedTextField(amount, { amount = it }, label = { Text(stringResource(R.string.tools_csv_amount)) },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.tools_title_label)) },
            modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.tools_csv_comment)) },
            modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(category, { category = it },
            label = { Text(stringResource(R.string.tools_category_label)) },
            modifier = Modifier.fillMaxWidth(), singleLine = true)
        Button(
            enabled = amount.trim().toBigDecimalOrNull()?.let { it > BigDecimal.ZERO } == true,
            onClick = {
                val value = amount.trim().toBigDecimalOrNull() ?: return@Button
                val tx = Transaction(
                    type = TransactionType.SPENT,
                    value = value,
                    date = Date.from((d.date ?: LocalDate.now()).atStartOfDay(ZoneId.systemDefault()).toInstant()),
                    comment = listOf(title, note).filter { it.isNotBlank() }.joinToString(" · "),
                    category = category.trim().takeIf { it.isNotEmpty() },
                )
                spends.addSpent(tx)
                ToolsStore.setAutomationDraft(context, null)
                draft = null
                input = ""
                app.showSnackbar(context.getString(R.string.tools_automation_saved))
            },
        ) { Text(stringResource(R.string.tools_automation_save)) }
    }
}
