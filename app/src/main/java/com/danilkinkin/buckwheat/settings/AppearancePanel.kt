package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.ui.*
import kotlinx.coroutines.launch

@Composable
internal fun AppearancePanel(
    initial: Appearance,
    saving: Boolean,
    failed: Boolean,
    onApply: (Appearance) -> Unit,
) {
    var mode by rememberSaveable { mutableStateOf(initial.mode) }
    var accent by rememberSaveable { mutableStateOf(initial.accent) }
    var font by rememberSaveable { mutableStateOf(initial.font) }
    var size by rememberSaveable { mutableStateOf(initial.size) }
    var spacing by rememberSaveable { mutableStateOf(initial.spacing) }
    val draft = Appearance(mode, accent, font, size, spacing)
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.NIGHT -> true
        ThemeMode.LIGHT -> false
    }
    // The sheet itself previews the draft. Leaving it without Apply keeps the saved look.
    BuckwheatTheme(darkTheme = dark, dynamicColor = true, appearance = draft) {
        Surface {
            Column(Modifier.fillMaxWidth().padding(bottom = LocalWindowInsets.current.calculateBottomPadding())) {
                SheetHeading(stringResource(R.string.settings_section_appearance))
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(scroll)
                        .padding(horizontal = spacing.gutter),
                    verticalArrangement = Arrangement.spacedBy(spacing.gap),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(spacing.gutter)) {
                            Text(stringResource(R.string.appearance_preview), style = MaterialTheme.typography.labelLarge)
                            Text(stringResource(R.string.safe_to_spend_label), style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    Options(R.string.theme_label, mode, listOf(
                        ThemeMode.SYSTEM to R.string.theme_system,
                        ThemeMode.LIGHT to R.string.theme_light,
                        ThemeMode.NIGHT to R.string.theme_dark,
                    )) { mode = it }
                    Options(R.string.appearance_accent, accent, listOf(
                        Accent.SYSTEM to R.string.appearance_auto,
                        Accent.WHEAT to R.string.appearance_wheat,
                        Accent.FOREST to R.string.appearance_forest,
                        Accent.OCEAN to R.string.appearance_ocean,
                        Accent.PLUM to R.string.appearance_plum,
                    )) { accent = it }
                    Options(R.string.appearance_font, font, listOf(
                        AppFont.MANROPE to R.string.appearance_manrope,
                        AppFont.SYSTEM to R.string.theme_system,
                        AppFont.SERIF to R.string.appearance_serif,
                    )) { font = it }
                    Options(R.string.appearance_text_size, size, listOf(
                        TextSize.SMALL to R.string.appearance_small,
                        TextSize.DEFAULT to R.string.appearance_default,
                        TextSize.LARGE to R.string.appearance_large,
                    )) { size = it }
                    Options(R.string.appearance_spacing, spacing, listOf(
                        LayoutSpacing.COMPACT to R.string.appearance_compact,
                        LayoutSpacing.STANDARD to R.string.appearance_default,
                        LayoutSpacing.ROOMY to R.string.appearance_roomy,
                    )) { spacing = it }
                    Text(
                        stringResource(R.string.appearance_spacing_help),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = spacing.rowPadding),
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (failed) {
                    Text(
                        stringResource(R.string.appearance_save_error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = spacing.gutter, vertical = 8.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        enabled = !saving,
                        onClick = {
                            val defaults = Appearance()
                            mode = defaults.mode
                            accent = defaults.accent
                            font = defaults.font
                            size = defaults.size
                            spacing = defaults.spacing
                            scope.launch { scroll.scrollTo(0) }
                        },
                    ) { Text(stringResource(R.string.appearance_reset)) }
                    Button(
                        enabled = !saving,
                        onClick = { onApply(draft) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.apply)) }
                }
            }
        }
    }
}

@Composable
private fun <T> Options(title: Int, current: T, values: List<Pair<T, Int>>, onSelect: (T) -> Unit) {
    Column {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            values.forEach { (value, label) ->
                val swatch = (value as? Accent)?.seed
                FilterChip(
                    selected = value == current,
                    onClick = { onSelect(value) },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(label), modifier = Modifier.weight(1f, fill = false))
                            // Reserve the same width so selecting a chip never moves its neighbours.
                            Spacer(Modifier.width(4.dp))
                            val ink = LocalContentColor.current
                            Canvas(Modifier.size(16.dp)) {
                                if (value == current) {
                                    val unit = size.width / 16f
                                    val joint = Offset(6f, 11.5f) * unit
                                    drawLine(ink, Offset(2f, 7.5f) * unit, joint, 2f * unit, StrokeCap.Round)
                                    drawLine(ink, joint, Offset(14f, 3.5f) * unit, 2f * unit, StrokeCap.Round)
                                }
                            }
                        }
                    },
                    leadingIcon = swatch?.let { colour ->
                        { Box(Modifier.size(14.dp).background(colour, CircleShape)) }
                    },
                )
            }
        }
    }
}
