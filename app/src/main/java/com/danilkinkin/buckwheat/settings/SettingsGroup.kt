package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.LocalUiDensity

@Composable
internal fun SettingsGroup(
    title: String,
    summary: String,
    icon: Int,
    searching: Boolean,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val spacing = LocalAppearance.current.spacing
    val density = LocalUiDensity.current
    val stateLabel = stringResource(if (expanded) R.string.settings_expanded else R.string.settings_collapsed)
    if (searching) {
        content()
        return
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gap),
    ) {
        Column {
            TextRow(
                text = title,
                icon = painterResource(icon),
                description = if (expanded) null else summary,
                endIcon = painterResource(if (expanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down),
                modifier = Modifier
                    .semantics {
                        heading()
                        stateDescription = stateLabel
                    }
                    .clickable(role = Role.Button) { expanded = !expanded },
            )
            if (expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(spacing.gap),
                    modifier = Modifier.padding(bottom = density.sectionPadding),
                ) { content() }
            }
        }
    }
}
