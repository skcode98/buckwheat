package com.danilkinkin.buckwheat.base

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.danilkinkin.buckwheat.ui.LocalAppearance

@Composable
internal fun SheetHeading(title: String) {
    val spacing = LocalAppearance.current.spacing
    Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { heading() }
            .padding(start = spacing.gutter, end = spacing.gutter, top = spacing.rowPadding, bottom = spacing.gutter),
    )
}
