package com.danilkinkin.buckwheat.editor.category

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.editor.EditorViewModel
import com.danilkinkin.buckwheat.settings.CategoriesManagementViewModel
import com.danilkinkin.buckwheat.ui.LocalCategoryOverrides

// Manual spend-category picker shown in the editor. Renders as a single collapsed pill
// ("Auto" by default) so the editor stays clean — tapping it opens a bottom-sheet list
// (CategorySelectorSheet) and the user assigns a category only if they want to. The choice
// is persisted on the transaction and never overwritten by the AI pass (which only fills
// null categories); picking "Auto" clears the manual assignment back to null (offline/AI
// categorization).
@Composable
fun CategorySelector(
    editorViewModel: EditorViewModel = hiltViewModel(),
    appViewModel: AppViewModel = hiltViewModel(),
    categoriesViewModel: CategoriesManagementViewModel = hiltViewModel(),
) {
    val selected by editorViewModel.currentCategory.collectAsStateWithLifecycle()
    val categories by categoriesViewModel.allCategories.collectAsStateWithLifecycle()
    val overrides = LocalCategoryOverrides.current
    val emojiByCategory = remember(categories) {
        categories.associate { it.name to it.emoji }
    }
    val selectedEmoji = selected?.let {
        overrides.emoji(it, SpendCategory.emojiFor(it, emojiByCategory[it]))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        AssistChip(
            onClick = {
                appViewModel.openSheet(PathState(CATEGORY_SELECTOR_SHEET))
            },
            label = {
                Text(
                    text = selected?.let { categoryDisplayName(it) }
                        ?: stringResource(R.string.category_auto),
                    style = MaterialTheme.typography.labelLarge,
                )
            },
            leadingIcon = {
                if (selectedEmoji == null) {
                    Icon(
                        painter = painterResource(R.drawable.ic_label),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Text(
                        text = selectedEmoji,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
            trailingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_down),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            ),
        )
    }
}

// Localized name for a persisted category value: predefined categories resolve to their
// localized label, user-created (custom) categories fall back to the raw stored name.
@Composable
fun categoryDisplayName(stored: String): String =
    SpendCategory.fromStored(stored)?.let { stringResource(it.labelRes) } ?: stored
