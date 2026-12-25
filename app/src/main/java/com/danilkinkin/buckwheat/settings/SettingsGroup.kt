package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.featureCardShape

// Settings are a two-level menu now: every group is a row that opens its own
// page. During a search the matching rows render inline instead, so a query can
// still reach any setting without opening each page.
@Composable
internal fun SettingsGroup(
    title: String,
    summary: String,
    icon: Int,
    searching: Boolean,
    onOpen: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val spacing = LocalAppearance.current.spacing
    if (searching) {
        content()
        return
    }
    Surface(
        shape = featureCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gutter),
    ) {
        TextRow(
            text = title,
            textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            icon = painterResource(icon),
            description = summary,
            endIcon = painterResource(R.drawable.ic_arrow_right),
            modifier = Modifier
                .semantics { heading() }
                .clickable(role = Role.Button) { onOpen() },
        )
    }
}
