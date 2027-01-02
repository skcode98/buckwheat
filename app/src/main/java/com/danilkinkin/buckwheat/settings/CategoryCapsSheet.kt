package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.ui.PrimaryAction
import androidx.compose.ui.text.font.FontWeight

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.categories.categoryCapPercent
import com.danilkinkin.buckwheat.data.categories.categoryBatteryFraction
import com.danilkinkin.buckwheat.tools.formatPercent
import com.danilkinkin.buckwheat.tools.rememberToolsExtras
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LinearProgressIndicator
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.editor.category.categoryDisplayName
import com.danilkinkin.buckwheat.history.SwipeActions
import com.danilkinkin.buckwheat.history.SwipeActionsConfig
import com.danilkinkin.buckwheat.ui.featureCardColors
import com.danilkinkin.buckwheat.ui.LocalCategoryOverrides
import com.danilkinkin.buckwheat.util.numberFormat
import java.math.BigDecimal

const val CATEGORY_CAPS_SHEET = "categoryCaps"

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun CategoryCapsSheet(
    categoriesViewModel: CategoriesManagementViewModel = hiltViewModel(),
    capsViewModel: CategoryCapsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val categories by categoriesViewModel.allCategories.collectAsStateWithLifecycle()
    val overrides = LocalCategoryOverrides.current
    val caps by capsViewModel.caps.collectAsStateWithLifecycle()
    val categorySpends by capsViewModel.categorySpends.collectAsStateWithLifecycle()
    val currency by capsViewModel.currency.collectAsStateWithLifecycle()

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    var editingCategoryName by remember { mutableStateOf<String?>(null) }
    val periodLimits by capsViewModel.periodLimits.collectAsStateWithLifecycle()
    val periodBudget by capsViewModel.budget.collectAsStateWithLifecycle()
    var newLimitCategory by remember { mutableStateOf("") }
    var newLimitValue by remember { mutableStateOf("") }
    var newLimitPercent by remember { mutableStateOf(false) }
    val limitRows = com.danilkinkin.buckwheat.tools.resolveBudgetCategoryRows(
        periodLimits, periodBudget, categorySpends,
    )
    val limitTotals = com.danilkinkin.buckwheat.tools.budgetCategoryTotals(limitRows)

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.category_caps_title))
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(bottom = navigationBarHeight),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    var expanded by androidx.compose.runtime.saveable.rememberSaveable {
                        mutableStateOf(false)
                    }
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        onClick = { expanded = !expanded },
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_info),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(R.string.category_caps_description),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    painterResource(
                                        if (expanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down
                                    ),
                                    contentDescription = stringResource(R.string.tools_callout_info),
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            AnimatedVisibility(visible = expanded) {
                                Column(
                                    Modifier.padding(start = 38.dp, end = 8.dp, bottom = 8.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.category_caps_auto_assign_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(
                                        onClick = { capsViewModel.autoAssignBudget(categories.map { it.name }) },
                                    ) {
                                        Text(stringResource(R.string.category_caps_auto_assign))
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "period_limits_header") {
                    com.danilkinkin.buckwheat.tools.StickyMetricHeader(
                        title = stringResource(R.string.tools_budget_limits),
                        metric = stringResource(
                            R.string.tools_limit_live_total,
                            numberFormat(context, limitTotals.first, currency, exact = true).trim(),
                            numberFormat(context, limitTotals.second, currency, exact = true).trim(),
                        ),
                    )
                }
                item(key = "period_limits_editor") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (limitRows.isEmpty()) {
                                    Text(
                                        stringResource(R.string.tools_budget_limits_empty),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OutlinedTextField(
                                        value = newLimitCategory,
                                        onValueChange = { newLimitCategory = it },
                                        label = { Text(stringResource(R.string.tools_category_label)) },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.large,
                                        modifier = Modifier.weight(1.2f),
                                    )
                                    OutlinedTextField(
                                        value = newLimitValue,
                                        onValueChange = { newLimitValue = it },
                                        label = { Text(if (newLimitPercent) "%" else stringResource(R.string.tools_item_cost)) },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.large,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(0.8f),
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    androidx.compose.material3.Checkbox(
                                        checked = newLimitPercent,
                                        onCheckedChange = { newLimitPercent = it },
                                    )
                                    Text(
                                        stringResource(R.string.tools_budget_limit_mode),
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                PrimaryAction(
                                    enabled = newLimitCategory.isNotBlank() &&
                                        com.danilkinkin.buckwheat.util.parsePositiveMoney(newLimitValue) != null,
                                    onClick = {
                                        val parsed = com.danilkinkin.buckwheat.util.parsePositiveMoney(newLimitValue)
                                        if (parsed != null) {
                                            capsViewModel.addOrUpdatePeriodLimit(
                                                newLimitCategory.trim(), parsed,
                                                if (newLimitPercent) com.danilkinkin.buckwheat.tools.LimitMode.PERCENT
                                                else com.danilkinkin.buckwheat.tools.LimitMode.ABSOLUTE,
                                            )
                                            newLimitCategory = ""
                                            newLimitValue = ""
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(stringResource(R.string.tools_budget_limit_add)) }
                            }
                        }
                        for (row in limitRows) {
                            val tone = when (row.status) {
                                com.danilkinkin.buckwheat.tools.LimitStatus.OVER -> MaterialTheme.colorScheme.error
                                com.danilkinkin.buckwheat.tools.LimitStatus.NEAR -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.primary
                            }
                            Surface(shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Column(Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(row.category, Modifier.weight(1f),
                                            style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            numberFormat(context, row.spent, currency, exact = true).trim() +
                                                " / " + numberFormat(context, row.limit, currency, exact = true).trim(),
                                            style = MaterialTheme.typography.labelLarge, color = tone,
                                        )
                                        TextButton(onClick = { capsViewModel.removePeriodLimit(row.category) }) {
                                            Text(stringResource(R.string.tools_remove))
                                        }
                                    }
                                    LinearProgressIndicator(
                                        progress = { (row.percent / 100f).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(6.dp),
                                        color = tone, trackColor = tone.copy(alpha = 0.16f),
                                    )
                                    Text(
                                        if (row.over > BigDecimal.ZERO)
                                            stringResource(R.string.cap_over_amount,
                                                numberFormat(context, row.over, currency, exact = true).trim())
                                        else stringResource(R.string.cap_left_amount,
                                            numberFormat(context, row.remaining.max(BigDecimal.ZERO), currency, exact = true).trim()),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (row.status == com.danilkinkin.buckwheat.tools.LimitStatus.OVER)
                                            MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "swipe_cue") {
                    Text(
                        stringResource(R.string.category_caps_swipe_cue),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                    )
                }
                items(categories, key = { "${it.id}_${it.name}" }) { item ->
                    SwipeActions(
                        startActionsConfig = SwipeActionsConfig(
                            threshold = 0.4f,
                            background = MaterialTheme.colorScheme.tertiaryContainer,
                            backgroundActive = MaterialTheme.colorScheme.tertiary,
                            iconTint = MaterialTheme.colorScheme.onTertiary,
                            icon = painterResource(R.drawable.ic_edit),
                            stayDismissed = false,
                            onDismiss = { editingCategoryName = item.name },
                        ),
                        endActionsConfig = SwipeActionsConfig(
                            threshold = 0.4f,
                            background = MaterialTheme.colorScheme.errorContainer,
                            backgroundActive = MaterialTheme.colorScheme.error,
                            iconTint = MaterialTheme.colorScheme.onError,
                            icon = painterResource(R.drawable.ic_delete_forever),
                            stayDismissed = false,
                            onDismiss = { capsViewModel.setCap(item.name, null) },
                        ),
                        modifier = Modifier.animateItem(),
                    ) { state ->
                        CategoryCapCard(
                            name = item.name,
                            emoji = overrides.emoji(
                                item.name,
                                SpendCategory.emojiFor(item.name, item.emoji),
                            ),
                            cap = caps[item.name],
                            spent = categorySpends[item.name] ?: BigDecimal.ZERO,
                            currency = currency,
                            isEditing = editingCategoryName == item.name,
                            onSetEditing = {
                                editingCategoryName = if (it) item.name else null
                            },
                            onSave = { capsViewModel.setCap(item.name, it) },
                            state = state,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
internal fun CategoryCapCard(
    name: String,
    emoji: String,
    cap: BigDecimal?,
    spent: BigDecimal,
    currency: ExtendCurrency,
    isEditing: Boolean,
    onSetEditing: (Boolean) -> Unit,
    onSave: (BigDecimal) -> Unit,
    state: SwipeToDismissBoxState,
) {
    val context = LocalContext.current
    val (toolsExtras, _) = rememberToolsExtras()
    val capDisplay = cap?.toPlainString()

    var capText by remember(name, cap) { mutableStateOf(capDisplay ?: "") }

    LaunchedEffect(isEditing) {
        if (isEditing) capText = capDisplay ?: ""
    }

    val hasCap = cap != null && cap > BigDecimal.ZERO

    Card(
        shape = swipeAnimatedCardShape(state),
        colors = featureCardColors(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Keep long category names separate from the amount columns.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(Modifier.size(40.dp), shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(emoji, style = MaterialTheme.typography.titleLarge)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = categoryDisplayName(name),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!isEditing) {
                    TextButton(onClick = {
                        capText = capDisplay.orEmpty()
                        onSetEditing(true)
                    }) {
                        Text(stringResource(if (hasCap) R.string.cap_edit else R.string.category_caps_set))
                    }
                }
            }

            // Progress bar
            if (hasCap && !isEditing) {
                Spacer(Modifier.height(12.dp))
                // Strip trailing zeros so a fractional cap like 2000.50 displays as 2,000.5
                // rather than 2,000.50 (stripTrailingZeros preserves significant decimals).
                val limit = requireNotNull(cap).stripTrailingZeros()
                val remaining = limit - spent
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.category_caps_spent), style = MaterialTheme.typography.labelMedium)
                        Text(
                            numberFormat(context, spent.stripTrailingZeros(), currency, exact = true).trim(),
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text(stringResource(R.string.category_caps_hint), style = MaterialTheme.typography.labelMedium)
                        Text(
                            numberFormat(context, limit, currency, exact = true).trim(),
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                val percent = categoryCapPercent(spent, limit)
                val tone = when {
                    percent >= 100 -> MaterialTheme.colorScheme.error
                    percent >= 80 -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.primary
                }
                LinearProgressIndicator(
                    progress = { categoryBatteryFraction(spent, limit) },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    color = tone, trackColor = tone.copy(alpha = 0.16f),
                    drawStopIndicator = {},
                )
                Spacer(Modifier.height(6.dp))
                val over = remaining.signum() < 0
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(
                            R.string.tools_category_cap_progress_value,
                            formatPercent(percent.toDouble(), toolsExtras.percentPrecision),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = tone,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (remaining.signum() == 0) stringResource(R.string.category_cap_reached_label)
                        else stringResource(
                            if (over) R.string.cap_over_amount else R.string.cap_left_amount,
                            numberFormat(context, remaining.abs(), currency, exact = true).trim(),
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Edit mode: inline field
            AnimatedVisibility(
                visible = isEditing,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    val parsed = com.danilkinkin.buckwheat.util.parsePositiveMoney(capText)
                    val save = {
                        if (parsed != null) {
                            onSave(parsed)
                            onSetEditing(false)
                        }
                    }
                    OutlinedTextField(
                        shape = MaterialTheme.shapes.large,
                        value = capText,
                        onValueChange = { capText = it },
                        isError = capText.isNotBlank() && parsed == null,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.category_caps_hint)) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { save() }),
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        TextButton(onClick = { onSetEditing(false) }) {
                            Text(stringResource(R.string.cancel))
                        }
                        PrimaryAction(enabled = parsed != null, onClick = save) {
                            Text(stringResource(R.string.cap_save))
                        }
                    }
                }
            }
        }
    }
}
