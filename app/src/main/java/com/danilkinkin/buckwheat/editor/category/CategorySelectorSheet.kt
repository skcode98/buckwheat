package com.danilkinkin.buckwheat.editor.category

import com.danilkinkin.buckwheat.base.SheetHeading

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.CheckedRow
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.editor.EditorViewModel
import com.danilkinkin.buckwheat.data.categories.MerchantCategoryMemory
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.settings.CategoriesManagementViewModel
import com.danilkinkin.buckwheat.settings.CategoryItem
import com.danilkinkin.buckwheat.tools.associatedTitleSuggestions
import com.danilkinkin.buckwheat.tools.matchAssociatedTitle
import com.danilkinkin.buckwheat.tools.rememberToolsTitles
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.LocalCategoryOverrides
import com.danilkinkin.buckwheat.ui.colorFor
import com.danilkinkin.buckwheat.ui.isNightMode

const val CATEGORY_SELECTOR_SHEET = "categorySelector"

// Bottom-sheet list backing the editor's category pill. Mirrors the app's other sheet
// pickers (CurrencyEditor) with CheckedRow rows: Auto, then the built-in predefined
// categories, then the user's saved custom categories. Selecting a row assigns the category
// to the transaction being edited and closes the sheet.
@Composable
fun CategorySelectorSheet(
    editorViewModel: EditorViewModel = hiltViewModel(),
    categoriesViewModel: CategoriesManagementViewModel = hiltViewModel(),
    onClose: () -> Unit = {},
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current

    val selected by editorViewModel.currentCategory.collectAsStateWithLifecycle()
    val categories by categoriesViewModel.allCategories.collectAsStateWithLifecycle()
    val overrides = LocalCategoryOverrides.current
    val comment by editorViewModel.currentComment.collectAsStateWithLifecycle()
    val rememberMerchant by editorViewModel.rememberMerchant.collectAsStateWithLifecycle()
    val merchant = remember(comment) { MerchantCategoryMemory.normalizeMerchant(comment) }
    val associatedTitles = rememberToolsTitles()
    val suggestedCategories = remember(associatedTitles, comment) {
        val exact = matchAssociatedTitle(associatedTitles, comment)
        if (exact != null) {
            listOf(exact.category)
        } else {
            associatedTitleSuggestions(associatedTitles, comment).map { it.category }
        }
    }

    val darkTheme = isNightMode()
    val highContrast = LocalAppearance.current.highContrast

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    // Keep the currently selected category visible even when it no longer exists in the
    // managed list (e.g. a custom category deleted after the transaction was categorized).
    val entries = remember(categories, selected) {
        val selectedName = selected
        if (selectedName != null && categories.none { it.name == selectedName }) {
            listOf(CategoryItem(name = selectedName)) + categories
        } else {
            categories
        }
    }
    val orderedEntries = remember(entries, suggestedCategories) {
        val ranks = suggestedCategories.withIndex().associate { it.value to it.index }
        entries.sortedBy { ranks[it.name] ?: Int.MAX_VALUE }
    }

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.category_selector_title))
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = navigationBarHeight)
            ) {
                // Remember-for-merchant applies to whichever category is picked next;
                // shown before the list so the choice is visible while picking.
                if (merchant.isNotBlank()) {
                    CheckedRow(
                        checked = rememberMerchant,
                        onValueChange = { editorViewModel.rememberMerchant.value = it },
                        text = stringResource(R.string.category_remember_merchant, merchant),
                        description = stringResource(
                            R.string.category_remember_merchant_description,
                        ),
                    )
                    HorizontalDivider()
                }
                CheckedRow(
                    checked = selected == null,
                    onValueChange = {
                        editorViewModel.currentCategory.value = null
                        onClose()
                    },
                    text = stringResource(R.string.category_auto),
                )
                orderedEntries.forEach { item ->
                    val isSelected = selected == item.name
                    val itemColor = overrides.colorFor(item.name, darkTheme, highContrast)
                    CheckedRow(
                        checked = isSelected,
                        onValueChange = {
                            editorViewModel.currentCategory.value = item.name
                            onClose()
                        },
                        text = "${overrides.emoji(item.name, SpendCategory.emojiFor(item.name, item.emoji))}  " +
                            categoryDisplayName(item.name),
                        startContent = { CategoryColorDot(itemColor, isSelected) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryColorDot(color: Color, selected: Boolean) {
    Box(
        modifier = Modifier.size(40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(color),
        )
        if (selected) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
            )
        }
    }
}
