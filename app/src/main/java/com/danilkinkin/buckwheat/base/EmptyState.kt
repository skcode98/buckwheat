package com.danilkinkin.buckwheat.base

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Centered empty state (adapted from PennywiseAI's PennyWiseEmptyState pattern):
 * tonal icon, headline, width-capped description, optional action + slot.
 * Icon may be null for compact usages (e.g. drawer rows); [iconBackground] opts the
 * disc into a gradient instead of the default tonal fill.
 */
@Composable
fun EmptyState(
    modifier: Modifier = Modifier,
    icon: Painter? = null,
    iconBackground: Brush? = null,
    headline: String? = null,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    content: @Composable (() -> Unit)? = null,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            StateIcon(icon, brush = iconBackground)
            Spacer(Modifier.height(16.dp))
        }
        if (!headline.isNullOrBlank()) {
            Text(
                text = headline,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 280.dp),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
        if (content != null) {
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

// Soft two-tone accent disc for empty states that opt into a gradient icon. Callers pass
// it as EmptyState.iconBackground; the default disc is an accent-tinted primaryContainer.
@Composable
fun emptyStateIconGradient(): Brush = Brush.linearGradient(
    colors = listOf(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer,
    ),
)

@Composable
internal fun StateIcon(
    icon: Painter,
    background: Color = MaterialTheme.colorScheme.primaryContainer,
    tint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    brush: Brush? = null,
) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(MaterialTheme.shapes.large)
            .then(
                if (brush != null) {
                    Modifier.background(brush)
                } else {
                    Modifier.background(background)
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(32.dp),
        )
    }
}
