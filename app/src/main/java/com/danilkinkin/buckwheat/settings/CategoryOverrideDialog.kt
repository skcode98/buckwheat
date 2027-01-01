package com.danilkinkin.buckwheat.settings

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.EmojiPicker
import com.danilkinkin.buckwheat.base.profileInk
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.editor.category.categoryDisplayName
import com.danilkinkin.buckwheat.ui.CategoryOverride
import com.danilkinkin.buckwheat.ui.CategoryPalette
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.automaticCategoryColor
import com.danilkinkin.buckwheat.ui.isNightMode

// Per-category colour/icon editor opened from the categories management list. Colours are
// limited to the validated CategoryPalette slots (never a free colour wheel), so contrast
// and colour-vision guarantees carry over from CategoryPaletteTest.
@Composable
internal fun CategoryOverrideDialog(
    name: String,
    savedEmoji: String,
    current: CategoryOverride?,
    onDismiss: () -> Unit,
    onApply: (CategoryOverride?) -> Unit,
) {
    val darkTheme = isNightMode()
    val highContrast = LocalAppearance.current.highContrast
    val palette = CategoryPalette.colors(darkTheme, highContrast)
    var colorIndex by remember(name, current) { mutableStateOf(current?.colorIndex) }
    var emoji by remember(name, current) { mutableStateOf(current?.emoji) }
    val automaticEmoji = SpendCategory.emojiFor(name, savedEmoji)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.categories_override_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = categoryDisplayName(name),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                    text = stringResource(R.string.categories_override_color),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = colorIndex == null,
                        onClick = { colorIndex = null },
                        label = { Text(stringResource(R.string.category_auto)) },
                        leadingIcon = {
                            Box(
                                Modifier
                                    .size(18.dp)
                                    .background(
                                        automaticCategoryColor(name, darkTheme, highContrast),
                                        CircleShape,
                                    ),
                            )
                        },
                    )
                    palette.forEachIndexed { index, color ->
                        ColorSwatch(
                            color = color,
                            selected = colorIndex == index,
                            onClick = { colorIndex = index },
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.categories_override_icon),
                    style = MaterialTheme.typography.labelLarge,
                )
                EmojiPicker(
                    selected = emoji ?: automaticEmoji,
                    onSelect = { emoji = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (emoji != null) {
                    TextButton(onClick = { emoji = null }) {
                        Text(stringResource(R.string.category_auto))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(CategoryOverride(colorIndex = colorIndex, emoji = emoji)) }) {
                Text(stringResource(R.string.apply))
            }
        },
        dismissButton = {
            Row {
                if (current != null) {
                    TextButton(onClick = { onApply(null) }) {
                        Text(stringResource(R.string.categories_override_clear))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
            }
        },
    )
}

@Composable
private fun ColorSwatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                shape = CircleShape,
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_apply),
                contentDescription = null,
                tint = profileInk(color),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
