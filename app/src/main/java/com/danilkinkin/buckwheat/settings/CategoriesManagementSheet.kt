package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.base.SheetHeading

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.CATEGORY_EMOJI_OPTIONS
import com.danilkinkin.buckwheat.base.EmojiPicker
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.categories.MerchantCategoryMemory
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.entities.CategoryKeywordKind
import com.danilkinkin.buckwheat.data.entities.CategoryKeywordRule
import com.danilkinkin.buckwheat.data.entities.MerchantRule
import com.danilkinkin.buckwheat.editor.category.categoryDisplayName
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.LocalCategoryOverrides
import com.danilkinkin.buckwheat.ui.colorFor
import com.danilkinkin.buckwheat.ui.isNightMode
import com.danilkinkin.buckwheat.ui.saveCategoryOverrides
import java.io.IOException
import kotlinx.coroutines.launch

const val CATEGORIES_MANAGEMENT_SHEET = "categoriesManagement"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesManagementSheet(
    viewModel: CategoriesManagementViewModel = hiltViewModel(),
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val categories by viewModel.allCategories.collectAsStateWithLifecycle()
    val keywordRules by viewModel.keywordRules.collectAsStateWithLifecycle()
    val merchantRules by viewModel.merchantRules.collectAsStateWithLifecycle()
    val pendingRename by viewModel.pendingRename.collectAsStateWithLifecycle()
    val pendingDelete by viewModel.pendingDelete.collectAsStateWithLifecycle()
    val learnPreview by viewModel.learnPreview.collectAsStateWithLifecycle()
    val learnResult by viewModel.learnResult.collectAsStateWithLifecycle()

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val overrides = LocalCategoryOverrides.current

    var editingId by remember { mutableStateOf<Int?>(null) }
    var editingText by remember { mutableStateOf("") }
    var editingEmoji by remember { mutableStateOf("") }
    var editingOverrideName by remember { mutableStateOf<String?>(null) }
    var overrideSaveFailed by remember { mutableStateOf(false) }
    var newCategoryText by remember { mutableStateOf("") }
    var newCategoryEmoji by remember { mutableStateOf(CATEGORY_EMOJI_OPTIONS.first()) }

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.categories_management_title))

            if (overrideSaveFailed) {
                Text(
                    text = stringResource(R.string.categories_override_save_error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                EmojiPicker(
                    selected = newCategoryEmoji,
                    onSelect = { newCategoryEmoji = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        shape = MaterialTheme.shapes.large,
                        value = newCategoryText,
                        onValueChange = { newCategoryText = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.categories_management_add_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (newCategoryText.isNotBlank()) {
                                    viewModel.addCategory(newCategoryText, newCategoryEmoji)
                                    newCategoryText = ""
                                }
                            }
                        ),
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(
                        onClick = {
                            if (newCategoryText.isNotBlank()) {
                                viewModel.addCategory(newCategoryText, newCategoryEmoji)
                                newCategoryText = ""
                            }
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = null,
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = navigationBarHeight),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                items(categories, key = { "${it.id}_${it.name}" }) { item ->
                    val isBuiltIn = item.id == null && SpendCategory.fromStored(item.name) != null
                    if (item.id != null && editingId == item.id) {
                        EditingCategoryRow(
                            currentName = editingText,
                            currentEmoji = editingEmoji,
                            keywordRules = keywordRules.filter { it.category == item.name },
                            onNameChange = { editingText = it },
                            onEmojiChange = { editingEmoji = it },
                            onAddKeyword = { viewModel.addKeyword(item.name, it) },
                            onDeleteKeyword = { viewModel.deleteKeyword(it) },
                            onMoveKeyword = { rule, up -> viewModel.moveKeyword(rule, up) },
                            onToggleKeyword = { viewModel.toggleKeywordKind(it) },
                            onSave = {
                                viewModel.requestRename(item.id, editingText, editingEmoji)
                                editingId = null
                                editingText = ""
                                editingEmoji = ""
                            },
                            onCancel = {
                                editingId = null
                                editingText = ""
                                editingEmoji = ""
                            },
                        )
                    } else {
                        CategoryItemRow(
                            item = item,
                            isBuiltIn = isBuiltIn,
                            emoji = overrides.emoji(
                                item.name,
                                SpendCategory.emojiFor(item.name, item.emoji),
                            ),
                            onOverride = {
                                overrideSaveFailed = false
                                editingOverrideName = item.name
                            },
                            onEdit = if (item.id != null) {
                                {
                                    editingId = item.id
                                    editingText = item.name
                                    editingEmoji = item.emoji
                                }
                            } else null,
                            onSave = if (item.id == null && !isBuiltIn) {
                                { viewModel.addCategory(item.name) }
                            } else null,
                            onDelete = if (item.id != null) {
                                { viewModel.requestDelete(item) }
                            } else null,
                        )
                    }
                }

                item {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.categories_management_merchant_rules),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { viewModel.requestLearnFromHistory() }) {
                            Text(stringResource(R.string.categories_learn_from_history))
                        }
                    }
                }
                if (merchantRules.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.categories_management_merchant_rules_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                } else {
                    items(merchantRules, key = { "merchant_${it.id}" }) { rule ->
                        MerchantRuleRow(
                            rule = rule,
                            onDelete = { viewModel.deleteMerchantRule(rule.id) },
                        )
                    }
                }
            }
        }
    }

    pendingRename?.let { request ->
        RenameCategoryDialog(
            request = request,
            onConfirm = { viewModel.confirmRename() },
            onDismiss = { viewModel.cancelRename() },
        )
    }

    pendingDelete?.let { request ->
        DeleteCategoryDialog(
            request = request,
            onConfirm = { viewModel.confirmDelete() },
            onDismiss = { viewModel.cancelDelete() },
        )
    }

    learnPreview?.let { drafts ->
        LearnFromHistoryDialog(
            drafts = drafts,
            onConfirm = { viewModel.confirmLearnFromHistory() },
            onDismiss = { viewModel.cancelLearnFromHistory() },
        )
    }

    learnResult?.let { updated ->
        AlertDialog(
            onDismissRequest = { viewModel.clearLearnResult() },
            title = { Text(stringResource(R.string.categories_learn_from_history_title)) },
            text = { Text(stringResource(R.string.categories_learn_from_history_result, updated)) },
            confirmButton = {
                TextButton(onClick = { viewModel.clearLearnResult() }) {
                    Text(stringResource(R.string.categories_learn_from_history_done))
                }
            },
        )
    }

    editingOverrideName?.let { name ->
        CategoryOverrideDialog(
            name = name,
            savedEmoji = categories.firstOrNull { it.name == name }?.emoji.orEmpty(),
            current = overrides[name],
            onDismiss = { editingOverrideName = null },
            onApply = { override ->
                editingOverrideName = null
                scope.launch {
                    try {
                        saveCategoryOverrides(context, overrides.withOverride(name, override))
                    } catch (_: IOException) {
                        overrideSaveFailed = true
                    }
                }
            },
        )
    }
}

@Composable
private fun CategoryItemRow(
    item: CategoryItem,
    isBuiltIn: Boolean,
    emoji: String,
    onOverride: () -> Unit,
    onEdit: (() -> Unit)?,
    onSave: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryOverrideBadge(name = item.name, emoji = emoji, onClick = onOverride)
        Spacer(Modifier.width(8.dp))
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .weight(1f),
        ) {
            Box(Modifier.padding(horizontal = 16.dp)) {
                Text(
                    text = categoryDisplayName(item.name),
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        if (isBuiltIn) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.categories_management_builtin),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(12.dp))
        } else {
            Spacer(Modifier.width(8.dp))
            if (onSave != null) {
                IconButton(onClick = onSave) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = stringResource(R.string.categories_management_add_hint),
                    )
                }
            }
            if (onEdit != null) {
                IconButton(onClick = onEdit) {
                    Icon(
                        painter = painterResource(R.drawable.ic_edit),
                        contentDescription = stringResource(R.string.categories_management_edit),
                    )
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete_forever),
                        contentDescription = stringResource(R.string.categories_management_delete),
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryOverrideBadge(name: String, emoji: String, onClick: () -> Unit) {
    val darkTheme = isNightMode()
    val highContrast = LocalAppearance.current.highContrast
    val overrides = LocalCategoryOverrides.current
    val color = overrides.colorFor(name, darkTheme, highContrast)
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.18f))
            .border(2.dp, color, CircleShape)
            .clickable(
                onClickLabel = stringResource(R.string.categories_override_open),
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = emoji,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
        )
    }
}

@Composable
private fun EditingCategoryRow(
    currentName: String,
    currentEmoji: String,
    keywordRules: List<CategoryKeywordRule>,
    onNameChange: (String) -> Unit,
    onEmojiChange: (String) -> Unit,
    onAddKeyword: (String) -> Unit,
    onDeleteKeyword: (Long) -> Unit,
    onMoveKeyword: (CategoryKeywordRule, Boolean) -> Unit,
    onToggleKeyword: (CategoryKeywordRule) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    var keywordText by remember { mutableStateOf("") }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.categories_management_edit),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )

            EmojiPicker(
                selected = currentEmoji.ifBlank { CATEGORY_EMOJI_OPTIONS.first() },
                onSelect = onEmojiChange,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                shape = MaterialTheme.shapes.large,
                value = currentName,
                onValueChange = onNameChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.categories_management_add_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave() }),
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Text(
                text = stringResource(R.string.categories_management_keywords),
                style = MaterialTheme.typography.titleSmall,
            )
            if (keywordRules.isEmpty()) {
                Text(
                    text = stringResource(R.string.categories_management_keyword_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            keywordRules.forEach { rule ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = rule.kindType == CategoryKeywordKind.INCLUDE,
                        onClick = { onToggleKeyword(rule) },
                        label = {
                            Text(
                                text = if (rule.kindType == CategoryKeywordKind.INCLUDE) {
                                    stringResource(R.string.categories_management_keyword_include)
                                } else {
                                    stringResource(R.string.categories_management_keyword_exclude)
                                },
                            )
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = rule.keyword,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { onMoveKeyword(rule, true) }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_up),
                            contentDescription = stringResource(R.string.categories_management_move_up),
                        )
                    }
                    IconButton(onClick = { onMoveKeyword(rule, false) }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_down),
                            contentDescription = stringResource(R.string.categories_management_move_down),
                        )
                    }
                    IconButton(onClick = { onDeleteKeyword(rule.id) }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.categories_management_delete),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    shape = MaterialTheme.shapes.large,
                    value = keywordText,
                    onValueChange = { keywordText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.categories_management_keyword_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (keywordText.isNotBlank()) {
                                onAddKeyword(keywordText)
                                keywordText = ""
                            }
                        }
                    ),
                )
                Spacer(Modifier.width(8.dp))
                FilledIconButton(
                    modifier = Modifier.size(48.dp),
                    onClick = {
                        if (keywordText.isNotBlank()) {
                            onAddKeyword(keywordText)
                            keywordText = ""
                        }
                    },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = stringResource(R.string.categories_management_keyword_hint),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.cancel))
                }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onSave) {
                    Text(stringResource(R.string.apply))
                }
            }
        }
    }
}

@Composable
private fun MerchantRuleRow(rule: MerchantRule, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = rule.pattern,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = rule.category,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            shape = CircleShape,
            color = if (rule.lockedByUser) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (rule.lockedByUser) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lock),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = stringResource(
                        if (rule.lockedByUser) R.string.categories_management_merchant_rule_locked
                        else R.string.categories_management_merchant_rule_auto
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (rule.lockedByUser) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        TextButton(onClick = onDelete, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.delete))
        }
    }
}

@Composable
private fun LearnFromHistoryDialog(
    drafts: List<MerchantCategoryMemory.MerchantLearningDraft>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.categories_learn_from_history_title)) },
        text = {
            Text(
                if (drafts.isEmpty()) {
                    stringResource(R.string.categories_learn_from_history_empty)
                } else {
                    stringResource(R.string.categories_learn_from_history_message, drafts.size)
                }
            )
        },
        confirmButton = {
            if (drafts.isNotEmpty()) {
                TextButton(onClick = onConfirm) {
                    Text(stringResource(R.string.categories_learn_from_history_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun RenameCategoryDialog(
    request: CategoryRenameRequest,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.categories_management_rename_title)) },
        text = {
            Text(
                stringResource(
                    R.string.categories_management_rename_message,
                    request.usage.transactions,
                    request.usage.archived,
                    request.usage.merchantRules,
                    request.usage.billItems,
                    request.newName,
                )
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.categories_management_rename_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun DeleteCategoryDialog(
    request: CategoryDeleteRequest,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.categories_management_delete_title)) },
        text = {
            Text(
                stringResource(
                    R.string.categories_management_delete_message,
                    request.usage.transactions,
                    request.usage.archived,
                    request.usage.merchantRules,
                )
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.categories_management_delete_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Preview
@Composable
private fun PreviewCategoriesManagement() {
    BuckwheatTheme {
        CategoriesManagementSheet()
    }
}
