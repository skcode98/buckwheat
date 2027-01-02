package com.danilkinkin.buckwheat.settings

import androidx.compose.runtime.LaunchedEffect
import com.danilkinkin.buckwheat.ui.PrimaryAction
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.ImeAwareAlertDialog
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.tools.ToolsStore
import com.danilkinkin.buckwheat.tools.ParsedQuery
import com.danilkinkin.buckwheat.tools.SearchFilters
import com.danilkinkin.buckwheat.tools.parseNaturalQuery
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.categories.categoryKeyForName
import com.danilkinkin.buckwheat.history.History
import com.danilkinkin.buckwheat.parser.StatementParser
import kotlinx.coroutines.delay
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

const val SEARCH_HISTORY_SHEET = "searchHistory"

// Filters applied on top of the free-text search. Amount text stays raw until it
// is parsed, so an in-progress "12," never turns into a filter by accident.
data class HistoryFilterValues(
    val minAmount: String = "",
    val maxAmount: String = "",
    val category: String? = null,
    val monthKey: String = "",
    val tagWords: String = "",
) {
    val isActive: Boolean
        get() = minAmount.isNotBlank() || maxAmount.isNotBlank() || category != null ||
            monthKey.isNotBlank() || tagWords.isNotBlank()

    val month: YearMonth?
        get() = monthKey.takeIf { it.isNotBlank() }?.let {
            runCatching { YearMonth.parse(it) }.getOrNull()
        }
}

val HistoryFilterValuesSaver = listSaver<HistoryFilterValues, String>(
    save = {
        listOf(it.minAmount, it.maxAmount, it.category.orEmpty(), it.monthKey, it.tagWords)
    },
    restore = {
        HistoryFilterValues(
            minAmount = it[0],
            maxAmount = it[1],
            category = it[2].takeIf(String::isNotEmpty),
            monthKey = it[3],
            tagWords = it[4],
        )
    },
)

@Composable
fun SearchHistorySheet(
    appViewModel: AppViewModel = hiltViewModel(),
    categoriesViewModel: CategoriesManagementViewModel = hiltViewModel(),
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val categories by categoriesViewModel.allCategories.collectAsStateWithLifecycle()
    val persisted = remember { ToolsStore.searchFilters(context, "history") }
    var searchQuery by rememberSaveable { mutableStateOf(persisted.query) }
    var filters by rememberSaveable(stateSaver = HistoryFilterValuesSaver) {
        mutableStateOf(
            HistoryFilterValues(
                minAmount = persisted.minAmount,
                maxAmount = persisted.maxAmount,
                category = persisted.category,
                monthKey = persisted.dateFrom?.let { YearMonth.from(it).toString() }.orEmpty(),
                tagWords = persisted.tagWords,
            )
        )
    }
    var appliedQuery by remember { mutableStateOf(searchQuery) }
    LaunchedEffect(searchQuery) {
        if (appliedQuery != searchQuery) {
            delay(500)
            appliedQuery = searchQuery
        }
    }
    LaunchedEffect(searchQuery, filters) {
        ToolsStore.setSearchFilters(
            context, "history",
            SearchFilters(
                query = searchQuery,
                minAmount = filters.minAmount,
                maxAmount = filters.maxAmount,
                category = filters.category,
                dateFrom = filters.month?.atDay(1),
                dateTo = filters.month?.atEndOfMonth(),
                tagWords = filters.tagWords,
            ),
        )
    }
    // Natural query syntax is parsed once per debounced query; explicit filter fields win
    // when both specify the same dimension.
    val parsed = remember(appliedQuery) { parseNaturalQuery(appliedQuery) }
    // Locale-tolerant parse ("12,50" is 12.50, "1,500" is 1500) — stripping commas
    // turned 12,5 into 125 and silently disabled the filter on invalid input.
    val minAmount = StatementParser.parseStatementAmount(filters.minAmount) ?: parsed.minAmount
    val maxAmount = StatementParser.parseStatementAmount(filters.maxAmount) ?: parsed.maxAmount
    val month = filters.month
    val activeCategory = filters.category ?: parsed.category
    val fromDate = month?.atDay(1) ?: parsed.from
    val toDate = month?.atEndOfMonth() ?: parsed.to
    val combinedTags = listOf(filters.tagWords, parsed.tags.joinToString(" "))
        .filter { it.isNotBlank() }.joinToString(" ")

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column(Modifier.fillMaxSize()) {
            HistorySearchControls(
                searchQuery = searchQuery,
                onQueryChange = { searchQuery = it },
                filters = filters,
                onFiltersChange = { filters = it },
                categories = categories.map { it.name },
                parsed = parsed,
            )

            History(
                modifier = Modifier.weight(1f),
                readOnly = true,
                topAligned = true,
                searchQuery = parsed.freeText,
                amountMin = minAmount,
                amountMax = maxAmount,
                onlyCategoryKey = activeCategory?.let { categoryKeyForName(it) },
                dateFrom = fromDate,
                dateTo = toDate,
                tagWords = combinedTags,
                emptyContent = {
                    Box(
                        Modifier.fillMaxSize().padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EmptyState(
                                icon = painterResource(R.drawable.ic_search),
                                headline = stringResource(R.string.search_history_empty_headline),
                                description = stringResource(R.string.search_history_empty_desc),
                            )
                            if (categories.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    categories.take(6).forEach { category ->
                                        AssistChip(
                                            onClick = { searchQuery = "category:${category.name}" },
                                            label = { Text(category.name, maxLines = 1) },
                                            colors = AssistChipDefaults.assistChipColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
            )
        }
    }
}

/** Removes query tokens belonging to one parsed dimension when its chip is dismissed. */
internal fun stripQueryTokens(query: String, kind: String): String {
    val amountRegex = Regex("^(amount\\s*)?(>=|<=|>|<|=|:)?\\s*-?\\d+(?:[.,]\\d+)?$", RegexOption.IGNORE_CASE)
    return query.split(Regex("\\s+")).filter { token ->
        val lower = token.lowercase(Locale.ROOT)
        when (kind) {
            "amount" -> !(amountRegex.matches(token) && (lower.startsWith("amount") ||
                token.any { it in "><=:" || token.contains("..") }))
            "date" -> !(lower.startsWith("from:") || lower.startsWith("to:") ||
                lower.startsWith("after:") || lower.startsWith("before:") || lower.startsWith("date:"))
            "category" -> !lower.startsWith("category:")
            "tag" -> !(lower.startsWith("tag:") || lower.startsWith("#"))
            else -> true
        }
    }.joinToString(" ")
}

@Composable
internal fun HistorySearchControls(
    searchQuery: String,
    onQueryChange: (String) -> Unit,
    filters: HistoryFilterValues,
    onFiltersChange: (HistoryFilterValues) -> Unit,
    categories: List<String>,
    parsed: ParsedQuery = ParsedQuery(),
) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(end = 12.dp),
        ) {
            Box(Modifier.weight(1f)) {
                SheetHeading(stringResource(R.string.search_history_title))
            }
            HistoryFilterButton(filters, categories, onFiltersChange)
        }

        OutlinedTextField(
            shape = MaterialTheme.shapes.large,
            value = searchQuery,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            placeholder = { Text(stringResource(R.string.search_history_hint)) },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.clear_search_query),
                        )
                    }
                }
            },
            singleLine = true,
        )
        val parsedActive = parsed.minAmount != null || parsed.maxAmount != null || parsed.from != null ||
            parsed.to != null || parsed.tags.isNotEmpty() || parsed.category != null
        if (filters.isActive || parsedActive) {
            val hidden = com.danilkinkin.buckwheat.util.NumberDisplayConfig.maskAmounts
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                if (filters.monthKey.isNotBlank()) ActiveFilter(monthLabel(filters.monthKey)) {
                    onFiltersChange(filters.copy(monthKey = ""))
                }
                filters.category?.let { ActiveFilter(it) { onFiltersChange(filters.copy(category = null)) } }
                if (filters.minAmount.isNotBlank()) ActiveFilter(
                    if (hidden) stringResource(R.string.search_amount_min) else "≥ ${filters.minAmount}",
                ) { onFiltersChange(filters.copy(minAmount = "")) }
                if (filters.maxAmount.isNotBlank()) ActiveFilter(
                    if (hidden) stringResource(R.string.search_amount_max) else "≤ ${filters.maxAmount}",
                ) { onFiltersChange(filters.copy(maxAmount = "")) }
                if (filters.tagWords.isNotBlank()) ActiveFilter(filters.tagWords) {
                    onFiltersChange(filters.copy(tagWords = ""))
                }
                // Query-derived filters are chips too; dismissing one edits the query text.
                if (parsed.minAmount != null || parsed.maxAmount != null) ActiveFilter(
                    if (hidden) stringResource(R.string.search_amount_min) else listOfNotNull(
                        parsed.minAmount?.let { "≥ ${it.toPlainString()}" },
                        parsed.maxAmount?.let { "≤ ${it.toPlainString()}" },
                    ).joinToString(" "),
                ) { onQueryChange(stripQueryTokens(searchQuery, "amount")) }
                if (parsed.from != null || parsed.to != null) ActiveFilter(
                    listOfNotNull(parsed.from?.toString(), parsed.to?.toString()).joinToString("–"),
                ) { onQueryChange(stripQueryTokens(searchQuery, "date")) }
                parsed.category?.let { cat ->
                    ActiveFilter(cat) { onQueryChange(stripQueryTokens(searchQuery, "category")) }
                }
                if (parsed.tags.isNotEmpty()) ActiveFilter(parsed.tags.joinToString(" ") { "#$it" }) {
                    onQueryChange(stripQueryTokens(searchQuery, "tag"))
                }
            }
        }
    }
}

@Composable
private fun ActiveFilter(label: String, remove: () -> Unit) {
    androidx.compose.material3.InputChip(
        selected = true, onClick = remove, modifier = Modifier.padding(end = 6.dp),
        label = {
            Text(label, modifier = Modifier.widthIn(max = 180.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingIcon = {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.remove_selection, label))
        },
    )
}

@Composable
internal fun HistoryFilterButton(
    filters: HistoryFilterValues,
    categories: List<String>,
    onApply: (HistoryFilterValues) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val active = filters.isActive
    val activeLabel = stringResource(R.string.history_filter_active_desc)
    IconButton(
        onClick = { open = true },
        modifier = Modifier.semantics { if (active) stateDescription = activeLabel },
    ) {
        BadgedBox(badge = { if (active) Badge(containerColor = MaterialTheme.colorScheme.primary) }) {
            Icon(
                painterResource(R.drawable.ic_amount_filter),
                contentDescription = stringResource(R.string.history_filter_cd),
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    if (!open) return

    // The dialog owns its edits until Apply; the sheet keeps the last applied set.
    var lower by remember { mutableStateOf(filters.minAmount) }
    var upper by remember { mutableStateOf(filters.maxAmount) }
    var category by remember { mutableStateOf(filters.category) }
    var monthKey by remember { mutableStateOf(filters.monthKey) }
    var tagWords by remember { mutableStateOf(filters.tagWords) }
    val dirty = lower.isNotBlank() || upper.isNotBlank() || category != null ||
        monthKey.isNotBlank() || tagWords.isNotBlank()

    ImeAwareAlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.history_filter_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (com.danilkinkin.buckwheat.util.NumberDisplayConfig.maskAmounts) {
                    RevealAmounts()
                } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = lower,
                        onValueChange = { lower = it },
                        label = { Text(stringResource(R.string.search_amount_min)) },
                        shape = MaterialTheme.shapes.large,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = upper,
                        onValueChange = { upper = it },
                        label = { Text(stringResource(R.string.search_amount_max)) },
                        shape = MaterialTheme.shapes.large,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                // Both dropdowns share one row at equal width so the pair reads
                // as a single control instead of two stacked narrow chips.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterDropdownChip(
                        text = category ?: stringResource(R.string.history_filter_all_categories),
                        iconRes = R.drawable.ic_label,
                        selectedValue = category,
                        options = listOf(stringResource(R.string.history_filter_all_categories) to null) +
                            categories.map { it to it },
                        onSelect = { category = it },
                        modifier = Modifier.weight(1f),
                    )

                    FilterDropdownChip(
                        text = monthKey.takeIf { it.isNotBlank() }?.let(::monthLabel)
                            ?: stringResource(R.string.history_filter_any_month),
                        iconRes = R.drawable.ic_calendar,
                        calendar = true,
                        selectedValue = monthKey.takeIf { it.isNotBlank() },
                        options = listOf(stringResource(R.string.history_filter_any_month) to null) +
                            monthOptions(monthKey).map { monthLabel(it) to it },
                        onSelect = { monthKey = it.orEmpty() },
                        modifier = Modifier.weight(1f),
                    )
                }

                OutlinedTextField(
                    value = tagWords,
                    onValueChange = { tagWords = it },
                    label = { Text(stringResource(R.string.history_filter_tag_words)) },
                    shape = MaterialTheme.shapes.large,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = stringResource(R.string.tools_search_parse_hint) + "\n" +
                        stringResource(R.string.tools_search_persisted),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (dirty) {
                    TextButton(onClick = {
                        onApply(HistoryFilterValues())
                        open = false
                    }) { Text(stringResource(R.string.history_filter_clear_all)) }
                }
            }
        },
        confirmButton = {
            PrimaryAction(onClick = {
                onApply(
                    HistoryFilterValues(
                        minAmount = lower,
                        maxAmount = upper,
                        category = category,
                        monthKey = monthKey,
                        tagWords = tagWords,
                    ),
                )
                open = false
            }) { Text(stringResource(R.string.apply)) }
        },
        dismissButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun FilterDropdownChip(
    text: String,
    iconRes: Int,
    selectedValue: String?,
    options: List<Pair<String, String?>>,
    onSelect: (String?) -> Unit,
    calendar: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var chipWidthDp by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val selected = selectedValue != null
    val container = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    }
    val content = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = modifier.onGloballyPositioned { coords ->
            chipWidthDp = with(density) { coords.size.width.toDp() }
        },
    ) {
        AssistChip(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            label = {
                Text(
                    text = text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            trailingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_down),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = container,
                labelColor = content,
                leadingIconContentColor = content,
                trailingIconContentColor = content,
            ),
        )
        if (calendar && expanded) {
            MonthPicker(
                selected = selectedValue,
                options = options.mapNotNull { it.second },
                dismiss = { expanded = false },
                choose = {
                    onSelect(it)
                    expanded = false
                },
            )
        } else if (!calendar) DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .then(if (chipWidthDp > 0.dp) Modifier.width(chipWidthDp) else Modifier)
                .heightIn(max = 300.dp),
        ) {
            options.distinctBy { it.second }.forEach { (label, value) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    trailingIcon = if (value == selectedValue) {
                        {
                            Icon(
                                painter = painterResource(R.drawable.ic_apply),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}

private const val MONTH_OPTION_COUNT = 60
private val MONTH_LABEL_FORMATTER = DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault())

// Recent months, newest first, plus the selected month when it is older than the
// window so an applied filter always stays visible and clearable.
internal fun monthOptions(selectedKey: String): List<String> {
    val recent = (0 until MONTH_OPTION_COUNT).map {
        YearMonth.now().minusMonths(it.toLong()).toString()
    }
    return if (selectedKey.isNotBlank() && selectedKey !in recent) listOf(selectedKey) + recent else recent
}

internal fun monthLabel(key: String): String =
    runCatching { YearMonth.parse(key).format(MONTH_LABEL_FORMATTER) }.getOrDefault(key)

@Composable
internal fun MonthPicker(
    selected: String?,
    options: List<String>,
    dismiss: () -> Unit,
    clearLabel: Int? = R.string.history_filter_any_month,
    choose: (String?) -> Unit,
) {
    val years = options.mapNotNull { it.substringBefore('-').toIntOrNull() }.distinct().sorted()
    var year by rememberSaveable(selected) {
        mutableStateOf(selected?.substringBefore('-')?.toIntOrNull() ?: YearMonth.now().year)
    }
    val index = years.indexOf(year)
    AlertDialog(
        onDismissRequest = dismiss,
        title = {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                IconButton(enabled = index > 0, onClick = { year = years[index - 1] }) {
                    Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.previous_year))
                }
                Text(year.toString(), style = MaterialTheme.typography.headlineSmall)
                IconButton(enabled = index < years.lastIndex, onClick = { year = years[index + 1] }) {
                    Icon(painterResource(R.drawable.ic_arrow_forward), stringResource(R.string.next_year))
                }
            }
        },
        text = {
            Column {
                (1..12).chunked(3).forEach { months ->
                    Row(Modifier.fillMaxWidth()) {
                        months.forEach { month ->
                            val date = YearMonth.of(year, month)
                            val key = date.toString()
                            val label = date.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault())
                            if (selected == key) {
                                PrimaryAction(
                                    onClick = { choose(key) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                ) { Text(label) }
                            } else {
                                TextButton({ choose(key) }, Modifier.weight(1f), enabled = key in options) {
                                    Text(label)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (clearLabel != null) TextButton({ choose(null) }) { Text(stringResource(clearLabel)) }
        },
        dismissButton = {
            TextButton(dismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
