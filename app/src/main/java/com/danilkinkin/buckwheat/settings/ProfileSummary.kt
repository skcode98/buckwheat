package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ImeAwareAlertDialog
import com.danilkinkin.buckwheat.base.ProfileAvatar
import com.danilkinkin.buckwheat.ui.featureCardShape

@Composable
internal fun ProfileSummary(name: String, onSave: (String) -> Unit) {
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = featureCardShape,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ProfileAvatar(name = name, size = 48.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    text = name.ifBlank { stringResource(R.string.settings_profile_title) },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.profile_on_device),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { draft = name }) {
                Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.edit))
            }
        }
    }
    if (draft != null) {
        ImeAwareAlertDialog(
            onDismissRequest = { draft = null },
            title = { Text(stringResource(R.string.settings_profile_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = draft.orEmpty(),
                        onValueChange = { draft = it },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        label = { Text(stringResource(R.string.settings_profile_name)) },
                        supportingText = { Text(stringResource(R.string.settings_profile_name_desc)) },
                        placeholder = { Text(stringResource(R.string.settings_profile_name_hint)) },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSave(draft.orEmpty())
                    draft = null
                }) { Text(stringResource(R.string.apply)) }
            },
            dismissButton = {
                TextButton(onClick = { draft = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}
