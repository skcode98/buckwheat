package com.danilkinkin.buckwheat.editor.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.editor.EditorViewModel

// Account picker for the editor (Item 2): a horizontally scrollable chip row under the
// category selector. When no account has been chosen yet the default (first) account is
// written into currentAccountId as soon as accounts load, so commits always store an
// explicit account instead of relying on null→default resolution later.
@Composable
fun AccountSelector(
    editorViewModel: EditorViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
) {
    val accounts by spendsViewModel.accounts.collectAsStateWithLifecycle()
    val multiAccountEnabled by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()
    val selectedId by editorViewModel.currentAccountId.collectAsStateWithLifecycle()

    if (accounts.isEmpty()) return

    LaunchedEffect(accounts, selectedId) {
        if (selectedId == null) {
            editorViewModel.currentAccountId.value = accounts.first().id
        }
    }

    val effectiveId = selectedId ?: accounts.first().id

    // Single-account mode (or only one account): nothing to choose, show no chip row.
    // The LaunchedEffect above still stores the default account id for commits.
    if (accounts.size <= 1 || !multiAccountEnabled) return

    Box(
        modifier = Modifier
            .padding(horizontal = 24.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            accounts.forEachIndexed { index, account ->
                if (index > 0) Spacer(Modifier.width(8.dp))
                val isSelected = account.id == effectiveId
                Surface(
                    shape = CircleShape,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    contentColor = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier
                        .height(36.dp)
                        .clip(CircleShape)
                        .clickable { editorViewModel.currentAccountId.value = account.id },
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = account.name,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}
