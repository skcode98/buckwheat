package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.editor.category.categoryDisplayName
import com.danilkinkin.buckwheat.util.NormalizationGroup

const val NORMALIZATION_SHEET = "nameNormalization"

@Composable
fun NormalizationSheet(
    viewModel: NormalizationViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    NormalizationContent(
        state = state,
        onRefresh = viewModel::refresh,
        onExact = { categories ->
            if (categories) viewModel.applyAllExactCategories() else viewModel.applyAllExactTags()
        },
        onApply = { categories, group, target ->
            if (categories) viewModel.applyCategoryGroup(group, target)
            else viewModel.applyTagGroup(group, target)
        },
    )
}

@Composable
internal fun NormalizationContent(
    state: NormalizationUiState,
    onRefresh: () -> Unit,
    onExact: (Boolean) -> Unit,
    onApply: (Boolean, NormalizationGroup, String) -> Unit,
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )
    var showCategories by rememberSaveable { mutableStateOf(false) }
    var confirmExact by rememberSaveable { mutableStateOf(false) }
    var pendingApply by androidx.compose.runtime.remember { mutableStateOf<Pair<NormalizationGroup, String>?>(null) }
    var dismissedKeys by remember { mutableStateOf(setOf<String>()) }
    val groups = (if (showCategories) state.categoryGroups else state.tagGroups)
        .filterNot { dismissedKeys.contains(groupDismissKey(showCategories, it.key)) }

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = navigationBarHeight),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "heading") {
                SheetHeading(stringResource(R.string.normalization_title))
            }

            item(key = "tabs") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = !showCategories,
                        enabled = !state.busy,
                        onClick = { showCategories = false },
                        label = { Text(stringResource(R.string.normalization_tab_tags)) },
                    )
                    FilterChip(
                        selected = showCategories,
                        enabled = !state.busy,
                        onClick = { showCategories = true },
                        label = { Text(stringResource(R.string.normalization_tab_categories)) },
                    )
                }
            }

            item(key = "summary") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.busy) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(
                                text = stringResource(R.string.normalization_busy),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        val exactCount = groups.count { it.exactCaseOnly }
                        OutlinedButton(
                            onClick = { confirmExact = true },
                            enabled = exactCount > 0 && !state.failed,
                        ) {
                            Text(stringResource(R.string.normalization_fix_all_exact))
                        }
                        state.updatedGroups?.let { count ->
                            Text(
                                text = if (count > 0) {
                                    stringResource(R.string.normalization_done, count)
                                } else {
                                    stringResource(R.string.normalization_nothing_to_fix)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (state.failed) {
                        Text(
                            text = stringResource(R.string.normalization_error),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(onClick = onRefresh, enabled = !state.busy) {
                            Text(stringResource(R.string.normalization_retry))
                        }
                    }
                }
            }

            if (groups.isEmpty() && !state.busy && !state.failed) {
                item(key = "empty") {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.normalization_empty),
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            items(groups, key = { (if (showCategories) "cat_" else "tag_") + it.key }) { group ->
                NormalizationGroupCard(
                    group = group,
                    isCategory = showCategories,
                    enabled = !state.busy && !state.failed,
                    onApply = { target -> pendingApply = group to target },
                    onReject = {
                        dismissedKeys = dismissedKeys + groupDismissKey(showCategories, group.key)
                        if (pendingApply?.first?.key == group.key) pendingApply = null
                    },
                )
            }
        }
    }

    if (confirmExact) {
        AlertDialog(
            onDismissRequest = { confirmExact = false },
            title = { Text(stringResource(R.string.normalization_confirm_title), style = MaterialTheme.typography.titleLarge) },
            text = { Text(stringResource(R.string.normalization_confirm_exact)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmExact = false
                    onExact(showCategories)
                }) { Text(stringResource(R.string.normalization_apply)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmExact = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    pendingApply?.let { (group, target) ->
        AlertDialog(
            onDismissRequest = { pendingApply = null },
            title = { Text(stringResource(R.string.normalization_confirm_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    stringResource(
                        R.string.normalization_confirm_group,
                        if (showCategories) categoryDisplayName(target) else target,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingApply = null
                    onApply(showCategories, group, target)
                }) { Text(stringResource(R.string.normalization_apply)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingApply = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun NormalizationGroupCard(
    group: NormalizationGroup,
    isCategory: Boolean,
    enabled: Boolean,
    onApply: (String) -> Unit,
    onReject: () -> Unit,
) {
    val choices = (listOf(group.suggested) + group.variants.map { it.name }).distinct()
    var selectedTarget by rememberSaveable(group.key, group.suggested) { mutableStateOf(group.suggested) }
    val resolvedTarget = selectedTarget.takeIf { it in choices } ?: group.suggested
    val canApply = enabled && resolvedTarget.isNotBlank() && group.variants.any { it.name != resolvedTarget }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        if (group.exactCaseOnly) R.string.normalization_exact_hint
                        else R.string.normalization_fuzzy_hint
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.normalization_usage_count, group.variants.sumOf { it.count }),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = stringResource(R.string.normalization_suggested) + ": " +
                    normalizationDisplayName(group.suggested, isCategory),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.normalization_target_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    choices.forEach { choice ->
                        FilterChip(
                            selected = resolvedTarget == choice,
                            onClick = { selectedTarget = choice },
                            enabled = enabled,
                            label = { Text(normalizationDisplayName(choice, isCategory), maxLines = 1) },
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                group.variants.forEach { variant ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = normalizationDisplayName(variant.name, isCategory),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = buildString {
                                    append(stringResource(R.string.normalization_usage_count, variant.count))
                                    if (variant.isSaved) {
                                        append(" • ")
                                        append(stringResource(R.string.normalization_saved))
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (variant.name != resolvedTarget) {
                            Text(
                                text = "→ " + normalizationDisplayName(resolvedTarget, isCategory),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.normalization_reject_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onReject, enabled = enabled) {
                    Text(stringResource(R.string.normalization_reject))
                }
                Button(onClick = { onApply(resolvedTarget) }, enabled = canApply) {
                    Text(stringResource(R.string.normalization_apply))
                }
            }
        }
    }
}

private fun groupDismissKey(isCategory: Boolean, key: String): String =
    (if (isCategory) "cat:" else "tag:") + key

@Composable
private fun normalizationDisplayName(name: String, isCategory: Boolean): String =
    if (isCategory) categoryDisplayName(name) else name
