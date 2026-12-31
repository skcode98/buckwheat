package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.base.SheetHeading

import androidx.compose.foundation.layout.*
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
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.LocalSplitSpendNotes
import kotlinx.coroutines.launch

const val TAGS_MANAGEMENT_SHEET = "tagsManagement"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsManagementSheet(
    viewModel: TagsManagementViewModel = hiltViewModel(),
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val appViewModel: AppViewModel = hiltViewModel()
    val tags by viewModel.allTags.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val repository = remember(context) { SettingsRepository(context) }
    val scope = rememberCoroutineScope()
    val splitNotes = LocalSplitSpendNotes.current

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    var editingId by remember { mutableStateOf<Int?>(null) }
    var editingText by remember { mutableStateOf("") }
    var newTagText by remember { mutableStateOf("") }

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.tags_management_title))
            val notesEnabled = com.danilkinkin.buckwheat.ui.LocalTransactionNotesEnabled.current

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = navigationBarHeight),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "preferences") {
                    SectionCard(title = stringResource(R.string.settings_title)) {
                        CompactSwitchRow(
                            text = stringResource(R.string.transaction_notes),
                            checked = notesEnabled,
                            onClick = { scope.launch { repository.setTransactionNotesEnabled(!notesEnabled) } },
                        )
                        if (notesEnabled) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            CompactSwitchRow(
                                text = stringResource(R.string.spend_note_split),
                                checked = splitNotes,
                                onClick = { scope.launch { repository.setSplitSpendNotes(!splitNotes) } },
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        CompactActionRow(
                            icon = R.drawable.ic_edit,
                            text = stringResource(R.string.normalization_title),
                            supporting = stringResource(R.string.normalization_open_tags),
                            onClick = { appViewModel.openSheet(PathState(NORMALIZATION_SHEET)) },
                        )
                    }
                }

                item(key = "add_tag") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel(text = stringResource(R.string.tags_management_add_hint))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                shape = MaterialTheme.shapes.large,
                                value = newTagText,
                                onValueChange = { newTagText = it },
                                modifier = Modifier.weight(1f),
                                placeholder = { Text(stringResource(R.string.tags_management_add_hint)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        if (newTagText.isNotBlank()) {
                                            viewModel.addTag(newTagText)
                                            newTagText = ""
                                        }
                                    }
                                ),
                            )
                            Spacer(Modifier.width(8.dp))
                            FilledIconButton(
                                modifier = Modifier.size(48.dp),
                                onClick = {
                                    if (newTagText.isNotBlank()) {
                                        viewModel.addTag(newTagText)
                                        newTagText = ""
                                    }
                                },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_add),
                                    contentDescription = stringResource(R.string.tags_management_add_hint),
                                )
                            }
                        }
                    }
                }

                if (tags.isNotEmpty()) {
                    item(key = "saved_tags_label") {
                        SectionLabel(text = stringResource(R.string.tags_management_title))
                    }
                }

                items(tags, key = { "${it.id}_${it.name}" }) { tag ->
                    if (tag.id != null && editingId == tag.id) {
                        EditingTagRow(
                            currentName = editingText,
                            onNameChange = { editingText = it },
                            onSave = {
                                viewModel.updateTag(tag.id, editingText)
                                editingId = null
                                editingText = ""
                            },
                            onCancel = {
                                editingId = null
                                editingText = ""
                            },
                        )
                    } else {
                        TagItemRow(
                            tag = tag,
                            onEdit = if (tag.id != null) {
                                {
                                    editingId = tag.id
                                    editingText = tag.name
                                }
                            } else null,
                            onSave = if (tag.id == null) {
                                { viewModel.addTag(tag.name) }
                            } else null,
                            onDelete = if (tag.id != null) {
                                { viewModel.deleteTag(tag.id) }
                            } else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TagItemRow(
    tag: TagItem,
    onEdit: (() -> Unit)?,
    onSave: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tag.name,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (onSave != null) {
                IconButton(onClick = onSave, modifier = Modifier.size(48.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = stringResource(R.string.tags_management_add_hint),
                    )
                }
            }
            if (onEdit != null) {
                IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_edit),
                        contentDescription = stringResource(R.string.tags_management_edit),
                    )
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete_forever),
                        contentDescription = stringResource(R.string.tags_management_delete),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(text = title)
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
private fun CompactSwitchRow(
    text: String,
    checked: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

@Composable
private fun CompactActionRow(
    icon: Int,
    text: String,
    supporting: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = text, style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EditingTagRow(
    currentName: String,
    onNameChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            shape = MaterialTheme.shapes.large,
            value = currentName,
            onValueChange = onNameChange,
            modifier = Modifier.weight(1f),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSave() }),
        )
        Spacer(Modifier.width(8.dp))
        FilledIconButton(onClick = onSave, modifier = Modifier.size(48.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_apply),
                contentDescription = stringResource(R.string.apply),
            )
        }
        IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.cancel),
            )
        }
    }
}

@Preview
@Composable
private fun PreviewTagsManagement() {
    BuckwheatTheme {
        TagsManagementSheet()
    }
}
