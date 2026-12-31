package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.danilkinkin.buckwheat.util.NameNormalizer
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
    var showCategories by remember { mutableStateOf(false) }
    var confirmExact by remember { mutableStateOf(false) }
    var pendingGroup by remember { mutableStateOf<Pair<NormalizationGroup, String>?>(null) }
    val groups = if (showCategories) state.categoryGroups else state.tagGroups

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(bottom = navigationBarHeight),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
            SheetHeading(stringResource(R.string.normalization_title))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.busy) {
                    CircularProgressIndicator(modifier = Modifier.height(20.dp))
                    Text(stringResource(R.string.normalization_busy))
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
                        )
                    }
                }
            }
            if (state.failed) {
                Text(stringResource(R.string.normalization_error), modifier = Modifier.padding(16.dp))
                TextButton(onClick = onRefresh, enabled = !state.busy) {
                    Text(stringResource(R.string.normalization_retry))
                }
            }
            if (groups.isEmpty() && !state.busy && !state.failed) {
                Text(
                    text = stringResource(R.string.normalization_empty),
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            }
                items(groups, key = { it.key + showCategories }) { group ->
                    Column(Modifier.padding(horizontal = 16.dp)) {
                    NormalizationGroupCard(
                        group = group,
                        isCategory = showCategories,
                        enabled = !state.busy && !state.failed,
                        onApply = { target -> pendingGroup = group to target },
                    )
                    }
                }
        }
    }
    if (confirmExact) {
        AlertDialog(
            onDismissRequest = { confirmExact = false },
            title = { Text(stringResource(R.string.normalization_confirm_title)) },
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
    pendingGroup?.let { (group, target) ->
        AlertDialog(
            onDismissRequest = { pendingGroup = null },
            title = { Text(stringResource(R.string.normalization_confirm_title)) },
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
                    pendingGroup = null
                    onApply(showCategories, group, target)
                }) { Text(stringResource(R.string.normalization_apply)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingGroup = null }) { Text(stringResource(R.string.cancel)) }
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
) {
    var selectedTarget by remember(group.key, group.suggested) { mutableStateOf(group.suggested) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = stringResource(
                    if (group.exactCaseOnly) R.string.normalization_exact_hint
                    else R.string.normalization_fuzzy_hint
                ),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.normalization_suggested) + ": " +
                    normalizationDisplayName(group.suggested, isCategory),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.normalization_target_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(modifier = Modifier.fillMaxWidth()) {
                val choices = (listOf(group.suggested) + group.variants.map { it.name }).distinct()
                choices.forEach { choice ->
                    FilterChip(
                        selected = selectedTarget == choice,
                        onClick = { selectedTarget = choice },
                        enabled = enabled,
                        label = { Text(normalizationDisplayName(choice, isCategory)) },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            group.variants.forEach { variant ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = normalizationDisplayName(variant.name, isCategory) + "  (" +
                            stringResource(R.string.normalization_usage_count, variant.count) + ")" +
                            if (variant.isSaved) " • " + stringResource(R.string.normalization_saved) else "",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (variant.name != selectedTarget) {
                        Text(
                            text = "→ " + normalizationDisplayName(selectedTarget, isCategory),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = { onApply(selectedTarget) },
                enabled = enabled && selectedTarget.isNotBlank() &&
                    group.variants.any { it.name != selectedTarget },
            ) {
                Text(stringResource(R.string.normalization_apply))
            }
        }
    }
}

@Composable
private fun normalizationDisplayName(name: String, isCategory: Boolean): String =
    if (isCategory) categoryDisplayName(name) else name
