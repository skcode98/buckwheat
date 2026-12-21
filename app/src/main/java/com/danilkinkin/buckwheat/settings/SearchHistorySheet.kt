package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.danilkinkin.buckwheat.base.ImeAwareAlertDialog
import com.danilkinkin.buckwheat.base.SheetHeading

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.history.History
import com.danilkinkin.buckwheat.parser.StatementParser

const val SEARCH_HISTORY_SHEET = "searchHistory"

@Composable
fun SearchHistorySheet(
    appViewModel: AppViewModel = hiltViewModel(),
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var minAmountText by rememberSaveable { mutableStateOf("") }
    var maxAmountText by rememberSaveable { mutableStateOf("") }
    // Locale-tolerant parse ("12,50" is 12.50, "1,500" is 1500) — stripping commas
    // turned 12,5 into 125 and silently disabled the filter on invalid input.
    val minAmount = StatementParser.parseStatementAmount(minAmountText)
    val maxAmount = StatementParser.parseStatementAmount(maxAmountText)

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column(Modifier.fillMaxSize()) {
            HistorySearchControls(searchQuery, { searchQuery = it }, minAmountText, maxAmountText) { min, max ->
                minAmountText = min
                maxAmountText = max
            }

            History(
                modifier = Modifier.weight(1f),
                readOnly = true,
                searchQuery = searchQuery,
                amountMin = minAmount,
                amountMax = maxAmount,
            )
        }
    }
}

@Composable
internal fun HistorySearchControls(
    searchQuery: String,
    onQueryChange: (String) -> Unit,
    minAmountText: String,
    maxAmountText: String,
    onAmountsChange: (String, String) -> Unit,
) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(end = 12.dp),
        ) {
            Box(Modifier.weight(1f)) {
                SheetHeading(stringResource(R.string.search_history_title))
            }
            HistoryAmountFilter(minAmountText, maxAmountText, onAmountsChange)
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
    }
}

@Composable
internal fun HistoryAmountFilter(
    min: String,
    max: String,
    onApply: (String, String) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val active = min.isNotBlank() || max.isNotBlank()
    val activeLabel = stringResource(R.string.history_filter_active)
    IconButton(
        onClick = { open = true },
        modifier = Modifier.semantics { if (active) stateDescription = activeLabel },
    ) {
        BadgedBox(badge = { if (active) Badge(containerColor = MaterialTheme.colorScheme.primary) }) {
            Icon(
                painterResource(R.drawable.ic_amount_filter),
                contentDescription = stringResource(R.string.history_amount_filter),
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    if (!open) return

    var lower by rememberSaveable { mutableStateOf(min) }
    var upper by rememberSaveable { mutableStateOf(max) }
    ImeAwareAlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.history_amount_filter)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = lower,
                    onValueChange = { lower = it },
                    label = { Text(stringResource(R.string.search_amount_min)) },
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = upper,
                    onValueChange = { upper = it },
                    label = { Text(stringResource(R.string.search_amount_max)) },
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (active) {
                    TextButton(onClick = {
                        onApply("", "")
                        open = false
                    }) { Text(stringResource(R.string.history_clear_filter)) }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onApply(lower, upper)
                open = false
            }) { Text(stringResource(R.string.apply)) }
        },
        dismissButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) }
        },
    )
}
