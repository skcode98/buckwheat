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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import androidx.compose.ui.platform.LocalContext
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.di.SettingsRepository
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
            ButtonRow(
                icon = painterResource(R.drawable.ic_comment),
                text = stringResource(R.string.transaction_notes),
                description = stringResource(R.string.transaction_notes_description),
                onClick = { scope.launch { repository.setTransactionNotesEnabled(!notesEnabled) } },
                endContent = { Switch(checked = notesEnabled, onCheckedChange = null) },
            )
            if (notesEnabled) ButtonRow(
                icon = painterResource(R.drawable.ic_comment),
                text = stringResource(R.string.spend_note_split),
                description = stringResource(R.string.spend_note_split_description),
                onClick = { scope.launch { repository.setSplitSpendNotes(!splitNotes) } },
                endContent = { Switch(checked = splitNotes, onCheckedChange = null) },
            )
            ButtonRow(
                icon = painterResource(R.drawable.ic_edit),
                text = stringResource(R.string.normalization_title),
                description = stringResource(R.string.normalization_open_tags),
                onClick = { appViewModel.openSheet(PathState(NORMALIZATION_SHEET)) },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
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
                    onClick = {
                        if (newTagText.isNotBlank()) {
                            viewModel.addTag(newTagText)
                            newTagText = ""
                        }
                    },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = null,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = navigationBarHeight),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
                    text = tag.name,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        if (onSave != null) {
            IconButton(onClick = onSave) {
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = stringResource(R.string.tags_management_add_hint),
                )
            }
        }
        if (onEdit != null) {
            IconButton(onClick = onEdit) {
                Icon(
                    painter = painterResource(R.drawable.ic_edit),
                    contentDescription = stringResource(R.string.tags_management_edit),
                )
            }
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete_forever),
                    contentDescription = stringResource(R.string.tags_management_delete),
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
            .heightIn(56.dp),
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
        FilledIconButton(onClick = onSave) {
            Icon(
                painter = painterResource(R.drawable.ic_apply),
                contentDescription = stringResource(R.string.apply),
            )
        }
        IconButton(onClick = onCancel) {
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
