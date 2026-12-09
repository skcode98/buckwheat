package com.danilkinkin.buckwheat.editor.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.accounts.AccountColors
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.editor.EditorViewModel

// Account picker for the editor (Item 2): a horizontally scrollable chip row under the
// category selector. Preselects the last-used account (else the pinned default, else
// the first account) as soon as accounts load, so commits always store an explicit
// account. Tapping a chip also remembers it as last-used for the next spend.
@Composable
fun AccountSelector(
    editorViewModel: EditorViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
) {
    val accounts by spendsViewModel.accounts.collectAsStateWithLifecycle()
    val multiAccountEnabled by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()
    val balances by spendsViewModel.accountBalances.collectAsStateWithLifecycle()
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
                val accountColor = AccountColors.colorForId(account.id)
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
                        .clip(CircleShape)
                        .clickable {
                            editorViewModel.currentAccountId.value = account.id
                            spendsViewModel.setLastUsedAccountId(account.id)
                        },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(accountColor, CircleShape),
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            painter = painterResource(AccountColors.iconForType(account.type)),
                            contentDescription = null,
                            tint = accountColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text(
                                text = account.name,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                            )
                            Text(
                                text = (balances[account.id] ?: account.initialBalance)
                                    .setScale(0, java.math.RoundingMode.HALF_UP)
                                    .toPlainString(),
                                softWrap = false,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
