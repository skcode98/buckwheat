package com.danilkinkin.buckwheat.editor.account

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.accounts.AccountColors
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.editor.EditorViewModel

// Account picker for the editor (Item 2): a horizontally scrollable row of tiny
// cylindrical chips (color icon + short name) under the category selector. Preselects
// the last-used account (else the pinned default, else the first account) as soon as
// accounts load, so commits always store an explicit account. Tapping a chip also
// remembers it as last-used for the next spend.
@Composable
fun AccountSelector(
    editorViewModel: EditorViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
) {
    val accounts by spendsViewModel.accounts.collectAsStateWithLifecycle()
    val multiAccountEnabled by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()
    val lastUsedId by spendsViewModel.lastUsedAccountId.collectAsStateWithLifecycle()
    val selectedId by editorViewModel.currentAccountId.collectAsStateWithLifecycle()

    if (accounts.isEmpty()) return

    val defaultId = com.danilkinkin.buckwheat.accounts.AccountBalances.defaultAccountId(accounts)

    // Preselect only when nothing is chosen yet: overwriting on every accounts/
    // lastUsed emission could clobber the account of a transaction being edited.
    // In single-account mode the target is always the default (never last-used).
    LaunchedEffect(accounts, lastUsedId, defaultId, multiAccountEnabled) {
        if (editorViewModel.currentAccountId.value != null) return@LaunchedEffect
        val candidates = if (multiAccountEnabled) {
            listOfNotNull(lastUsedId, defaultId)
        } else {
            listOfNotNull(defaultId)
        }
        val target = candidates
            .firstOrNull { id -> accounts.any { it.id == id && !it.archived } }
        if (target != null) {
            editorViewModel.currentAccountId.value = target
        }
    }

    val effectiveId = selectedId ?: defaultId

    // Single-account mode (or only one account): nothing to choose, show no chip row.
    // The LaunchedEffect above still stores the effective account id for commits.
    if (accounts.size <= 1 || !multiAccountEnabled) return

    Box(
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            accounts.forEachIndexed { index, account ->
                if (index > 0) Spacer(Modifier.width(8.dp))
                val isSelected = account.id == effectiveId
                val accountColor = AccountColors.colorForAccount(account)
                Surface(
                    onClick = {
                        editorViewModel.currentAccountId.value = account.id
                        spendsViewModel.setLastUsedAccountId(account.id)
                    },
                    shape = RoundedCornerShape(percent = 50),
                    color = if (isSelected) {
                        accountColor.copy(alpha = 0.22f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    },
                    contentColor = if (isSelected) {
                        accountColor
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.height(32.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(AccountColors.iconForAccount(account)),
                            contentDescription = null,
                            tint = accountColor,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = shortAccountName(account.name),
                            softWrap = false,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

// Chips stay tiny: cap the visible name and ellipsize the rest.
private fun shortAccountName(name: String): String {
    val trimmed = name.trim()
    return if (trimmed.length > SHORT_NAME_MAX) {
        trimmed.take(SHORT_NAME_MAX).trimEnd() + "\u2026"
    } else {
        trimmed
    }
}

private const val SHORT_NAME_MAX = 8
