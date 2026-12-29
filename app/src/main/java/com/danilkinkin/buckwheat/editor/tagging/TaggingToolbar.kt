package com.danilkinkin.buckwheat.editor.tagging

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseInOutQuad
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import com.danilkinkin.buckwheat.ui.LocalSplitSpendNotes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.editor.EditStage
import com.danilkinkin.buckwheat.editor.EditorViewModel
import com.danilkinkin.buckwheat.editor.FocusController
import com.danilkinkin.buckwheat.patterns.TagSuggestion
import com.danilkinkin.buckwheat.ui.motionDuration

@Composable
fun TaggingToolbar(
    modifier: Modifier = Modifier,
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    editorViewModel: EditorViewModel = hiltViewModel(),
    editorFocusController: FocusController
) {
    val localDensity = LocalDensity.current

    val tags by spendsViewModel.tags.collectAsStateWithLifecycle(emptyList())
    val tagSuggestions by spendsViewModel.tagSuggestions.collectAsStateWithLifecycle(emptyList())
    val currentComment by editorViewModel.currentComment.collectAsStateWithLifecycle("")

    var showAddComment by remember { mutableStateOf(false) }
    var isEdit by remember { mutableStateOf(false) }

    val filteredSuggestions = remember(tagSuggestions, currentComment) {
        if (currentComment.isBlank()) {
            tagSuggestions.take(3)
        } else {
            tagSuggestions.filter {
                it.tag.contains(currentComment, ignoreCase = true)
            }.take(3)
        }
    }

    LaunchedEffect(Unit) {
        editorViewModel.stage.collect {
            showAddComment = it === EditStage.EDIT_SPENT
        }
    }

    Row(
        modifier = modifier.heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        if (showAddComment && !isEdit) {
            BoxWithConstraints(Modifier.weight(1f)) {
                val chipWidth = maxWidth
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState(), reverseScrolling = true),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tags.take(5).reversed().forEach { tag ->
                        Tag(value = tag, onClick = {
                            editorViewModel.currentComment.value =
                                if (tag == currentComment) "" else tag
                        })
                    }
                    filteredSuggestions.forEach { suggestion ->
                        TagSuggestionChip(
                            modifier = Modifier.width(chipWidth),
                            compact = chipWidth < 128.dp * localDensity.fontScale,
                            tag = suggestion.tag,
                            reasonRes = suggestion.reasonRes,
                            reasonArgs = suggestion.reasonArgs,
                            isSelected = suggestion.tag == currentComment,
                            onClick = {
                                editorViewModel.currentComment.value =
                                    if (suggestion.tag == currentComment) "" else suggestion.tag
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
        } else if (isEdit) {
            Spacer(Modifier.weight(1f))
        }
        CustomTag(
            onlyIcon = !isEdit,
            editorFocusController = editorFocusController,
            extendWidth = 240.dp,
            onEdit = { isEdit = it },
        )
        if (com.danilkinkin.buckwheat.ui.LocalTransactionNotesEnabled.current) SpendNoteButton(editorViewModel)
    }
}

@Composable
private fun SpendNoteButton(editor: EditorViewModel) {
    val split = LocalSplitSpendNotes.current
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(editor.openNoteEditor) {
        if (editor.openNoteEditor) {
            draft = editor.spendText(split).note
            editor.openNoteEditor = false
        }
    }
    FilledTonalIconButton(onClick = { draft = editor.spendText(split).note }) {
        Icon(
            painter = painterResource(R.drawable.ic_comment),
            contentDescription = stringResource(R.string.spend_notes),
        )
    }
    draft?.let { note ->
        AlertDialog(
            onDismissRequest = { draft = null },
            title = { Text(stringResource(R.string.spend_notes)) },
            text = {
                OutlinedTextField(
                    value = note,
                    onValueChange = { draft = it },
                    label = { Text(stringResource(R.string.spend_note_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 5,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    editor.setSpendText(editor.spendText(split).copy(note = note.trim()))
                    draft = null
                }) { Text(stringResource(R.string.spend_note_save)) }
            },
            dismissButton = {
                TextButton(onClick = { draft = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun TagSuggestionChip(
    modifier: Modifier,
    compact: Boolean,
    tag: String,
    reasonRes: Int,
    reasonArgs: List<Any>,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (isSelected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier,
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        contentColor = contentColor,
        border = if (isSelected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = if (compact) 3.dp else 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!compact) Icon(
                    painter = painterResource(R.drawable.ic_star),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = tag,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (!compact) Text(
                text = stringResource(reasonRes, *reasonArgs.toTypedArray()),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp,
                color = contentColor.copy(alpha = 0.7f),
            )
        }
    }
}
