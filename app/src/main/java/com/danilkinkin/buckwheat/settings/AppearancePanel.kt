package com.danilkinkin.buckwheat.settings

import android.os.Build

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.base.profileInk
import com.danilkinkin.buckwheat.ui.*
import java.text.NumberFormat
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
    var roundness by rememberSaveable { mutableStateOf(initial.roundness) }
    var density by rememberSaveable { mutableStateOf(initial.density) }
    var amoled by rememberSaveable { mutableStateOf(initial.amoled) }
    var highContrast by rememberSaveable { mutableStateOf(initial.highContrast) }
    var reduceMotion by rememberSaveable { mutableStateOf(initial.reduceMotion) }
    var keyShape by rememberSaveable { mutableStateOf(initial.keyShape) }
    var keyHeight by rememberSaveable { mutableStateOf(initial.keyHeight) }
    var icons by rememberSaveable { mutableStateOf(initial.iconStyle) }
    var buttonCorners by rememberSaveable { mutableStateOf(initial.buttonCorners) }
    var buttons by rememberSaveable { mutableStateOf(initial.buttonStyle) }
    var heightLocked by rememberSaveable { mutableStateOf(initial.keyboardHeightLocked) }
    var showGreeting by rememberSaveable { mutableStateOf(initial.showHomeGreeting) }
    var showIsland by rememberSaveable { mutableStateOf(initial.showDynamicIsland) }
    var islandSize by rememberSaveable { mutableStateOf(initial.dynamicIslandSize) }
    var islandShape by rememberSaveable { mutableStateOf(initial.dynamicIslandShape) }
    var islandLocation by rememberSaveable { mutableStateOf(initial.dynamicIslandLocation) }
    var customize by rememberSaveable { mutableStateOf(icons != buttons) }
    val draft = Appearance(
        mode, accent, font, size, spacing, roundness, density, amoled, highContrast, reduceMotion,
        keyShape, keyHeight, icons, buttons, buttonCorners,
        keyboardHeightLocked = heightLocked,
        keyboardHeightFraction = initial.keyboardHeightFraction,
        showHomeGreeting = showGreeting,
        showDynamicIsland = showIsland,
        dynamicIslandSize = islandSize,
        dynamicIslandShape = islandShape,
        dynamicIslandLocation = islandLocation,
    )
    var open by rememberSaveable { mutableStateOf(0) }
    var showPreview by rememberSaveable { mutableStateOf(true) }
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
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (showPreview) {
                        AppearancePreview(
                            controls = open == R.string.style_presets,
                            keyboard = open == R.string.look_keyboard,
                            onDismiss = { showPreview = false },
                        )
                    } else {
                        TextButton(
                            onClick = { showPreview = true },
                            modifier = Modifier.align(Alignment.Start).heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.appearance_preview_show))
                        }
                    }
                    val colours = stringResource(when (accent) {
                        Accent.SYSTEM -> R.string.appearance_material_you
                        Accent.WHEAT -> R.string.appearance_wheat
                        Accent.OCEAN -> R.string.appearance_ocean
                        Accent.FOREST -> R.string.appearance_forest
                        Accent.PLUM -> R.string.appearance_plum
                    })
                    val theme = stringResource(when (mode) {
                        ThemeMode.SYSTEM -> R.string.theme_system
                        ThemeMode.LIGHT -> R.string.theme_light
                        ThemeMode.NIGHT -> R.string.theme_dark
                    })
                    val group = AppearanceGroups(open) { open = if (open == it) 0 else it }
                    group.Panel(R.string.look_theme, if (dark) R.drawable.ic_dark_mode else R.drawable.ic_light_mode,
                        "$theme · $colours") {
                        Section(R.string.theme_label) {
                            ThemeChoices(mode) { mode = it }
                        }
                        Section(R.string.appearance_accent, supporting = R.string.appearance_accent_help) {
                            AccentChoices(accent, dark) { accent = it }
                        }
                        Section(R.string.style_collections) {
                            ChoiceRow {
                                listOf(
                                    Triple(R.string.style_coast, Accent.OCEAN, ControlStyle.TONAL),
                                    Triple(R.string.style_grove, Accent.FOREST, ControlStyle.OUTLINE),
                                    Triple(R.string.style_ink, Accent.PLUM, ControlStyle.DARK),
                                ).forEach { (title, seed, style) ->
                                    val corners = when (seed) {
                                        Accent.OCEAN -> CornerStyle.ROUNDED
                                        Accent.PLUM -> CornerStyle.SHARP
                                        else -> CornerStyle.DEFAULT
                                    }
                                    val selected = accent == seed && icons == style && buttons == style &&
                                        roundness == corners && buttonCorners == corners
                                    ChoiceTile(selected, {
                                        accent = seed
                                        icons = style
                                        buttons = style
                                        roundness = corners
                                        buttonCorners = corners
                                        scope.launch { scroll.scrollTo(0) }
                                    }, Modifier.weight(1f)) {
                                        Box(Modifier.size(22.dp).background(requireNotNull(seed.seed), CircleShape))
                                        Spacer(Modifier.height(4.dp))
                                        OptionLabel(stringResource(title))
                                    }
                                }
                            }
                        }
                    }
                    group.Panel(R.string.style_presets, R.drawable.ic_widgets,
                        if (icons == buttons) styleName(icons)
                        else stringResource(R.string.look_controls, styleName(icons), styleName(buttons))) {
                        StyleGrid(icons.takeIf { it == buttons }, showIcon = true, showButton = true) {
                            icons = it
                            buttons = it
                        }
                        if (icons != buttons) Text(stringResource(R.string.style_custom))
                        TextButton(onClick = { customize = !customize }) {
                            Text(stringResource(R.string.style_customize))
                        }
                        if (customize) {
                            Section(R.string.style_icons) {
                                StyleGrid(icons, showIcon = true, showButton = false) { icons = it }
                            }
                            Section(R.string.style_buttons) {
                                StyleGrid(buttons, showIcon = false, showButton = true) { buttons = it }
                            }
                        }
                    }
                    val family = stringResource(when (font) {
                        AppFont.MANROPE -> R.string.appearance_manrope
                        AppFont.SYSTEM -> R.string.theme_system
                        AppFont.SERIF -> R.string.appearance_serif
                    })
                    val scale = stringResource(when (size) {
                        TextSize.SMALL -> R.string.appearance_small
                        TextSize.DEFAULT -> R.string.appearance_default
                        TextSize.LARGE -> R.string.appearance_large
                    })
                    group.Panel(R.string.look_type, R.drawable.ic_edit, "$family · $scale") {
                        Section(R.string.appearance_font) {
                            FontChoices(font) { font = it }
                        }
                        Section(R.string.appearance_text_size) {
                            SizeChoices(size) { size = it }
                        }
                    }
                    val gaps = stringResource(when (spacing) {
                        LayoutSpacing.COMPACT -> R.string.appearance_compact
                        LayoutSpacing.STANDARD -> R.string.appearance_default
                        LayoutSpacing.ROOMY -> R.string.appearance_roomy
                    })
                    val rows = stringResource(when (density) {
                        UiDensity.COMPACT -> R.string.appearance_compact
                        UiDensity.DEFAULT -> R.string.appearance_default
                        UiDensity.COMFORTABLE -> R.string.appearance_comfortable
                    })
                    group.Panel(R.string.look_layout, R.drawable.ic_equalizer,
                        stringResource(R.string.look_dimensions, gaps, rows)) {
                        Section(R.string.appearance_spacing, supporting = R.string.appearance_spacing_help) {
                            SpacingChoices(spacing) { spacing = it }
                        }
                        Section(R.string.appearance_corners) {
                            CornerChoices(roundness) { roundness = it }
                        }
                        Section(R.string.button_corners) {
                            CornerChoices(buttonCorners) { buttonCorners = it }
                        }
                        Section(R.string.appearance_density, supporting = R.string.appearance_density_help) {
                            DensityChoices(density) { density = it }
                        }
                    }
                    val shape = stringResource(when (keyShape) {
                        KeyboardKeyShape.ROUNDED -> R.string.appearance_key_shape_rounded
                        KeyboardKeyShape.SQUARE -> R.string.appearance_key_shape_square
                        KeyboardKeyShape.PILL -> R.string.appearance_key_shape_pill
                    })
                    val height = stringResource(when (keyHeight) {
                        KeyboardKeyHeight.COMPACT -> R.string.appearance_compact
                        KeyboardKeyHeight.DEFAULT -> R.string.appearance_default
                        KeyboardKeyHeight.TALL -> R.string.appearance_tall
                    })
                    group.Panel(R.string.look_keyboard, R.drawable.ic_keyboard, "$shape · $height") {
                        Section(R.string.appearance_keyboard_keys) {
                            KeyShapeChoices(keyShape) { keyShape = it }
                        }
                        Section(R.string.appearance_key_height, supporting = R.string.appearance_key_height_help) {
                            KeyHeightChoices(keyHeight) { keyHeight = it }
                        }
                        ToggleSection(
                            title = R.string.appearance_keyboard_height_lock,
                            supporting = R.string.appearance_keyboard_height_lock_help,
                            checked = heightLocked,
                            onCheckedChange = { heightLocked = it },
                        )
                    }
                    val active = listOfNotNull(
                        if (amoled) stringResource(R.string.appearance_amoled) else null,
                        if (highContrast) stringResource(R.string.appearance_high_contrast) else null,
                        if (reduceMotion) stringResource(R.string.appearance_reduce_motion) else null,
                    )
                    group.Panel(R.string.look_access, R.drawable.ic_person,
                        if (active.isEmpty()) stringResource(R.string.look_access_hint)
                        else active.joinToString(" · ")) {
                        ToggleSection(
                            title = R.string.appearance_amoled,
                            supporting = R.string.appearance_amoled_help,
                            checked = amoled,
                            onCheckedChange = { amoled = it },
                        )
                        ToggleSection(
                            title = R.string.appearance_dynamic_island,
                            supporting = R.string.appearance_dynamic_island_help,
                            checked = showIsland,
                            onCheckedChange = { showIsland = it },
                        )
                        Section(R.string.appearance_island_size) {
                            IslandSizeChoices(islandSize) { islandSize = it }
                        }
                        Section(R.string.appearance_island_shape) {
                            IslandShapeChoices(islandShape) { islandShape = it }
                        }
                        Section(R.string.appearance_island_location) {
                            IslandLocationChoices(islandLocation) { islandLocation = it }
                        }
                        ToggleSection(
                            title = R.string.appearance_home_greeting,
                            supporting = R.string.appearance_home_greeting_help,
                            checked = showGreeting,
                            onCheckedChange = { showGreeting = it },
                        )
                        ToggleSection(
                            title = R.string.appearance_high_contrast,
                            supporting = R.string.appearance_high_contrast_help,
                            checked = highContrast,
                            onCheckedChange = { highContrast = it },
                        )
                        ToggleSection(
                            title = R.string.appearance_reduce_motion,
                            supporting = R.string.appearance_reduce_motion_help,
                            checked = reduceMotion,
                            onCheckedChange = { reduceMotion = it },
                        )
                    }
                    Spacer(Modifier.height(4.dp))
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
                    OutlinedButton(
                        enabled = !saving && !draft.isDefault,
                        onClick = {
                            val defaults = Appearance()
                            mode = defaults.mode
                            accent = defaults.accent
                            font = defaults.font
                            size = defaults.size
                            spacing = defaults.spacing
                            roundness = defaults.roundness
                            density = defaults.density
                            amoled = defaults.amoled
                            highContrast = defaults.highContrast
                            reduceMotion = defaults.reduceMotion
                            keyShape = defaults.keyShape
                            keyHeight = defaults.keyHeight
                            icons = defaults.iconStyle
                            buttons = defaults.buttonStyle
                            buttonCorners = defaults.buttonCorners
                            heightLocked = defaults.keyboardHeightLocked
                            showGreeting = defaults.showHomeGreeting
                            showIsland = defaults.showDynamicIsland
                            islandSize = defaults.dynamicIslandSize
                            islandShape = defaults.dynamicIslandShape
                            islandLocation = defaults.dynamicIslandLocation
                            open = 0
                            customize = false
                            scope.launch { scroll.scrollTo(0) }
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.appearance_reset)) }
                    PrimaryAction(
                        enabled = !saving && draft.differsFrom(initial),
                        onClick = { onApply(draft) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.apply)) }
                }
            }
        }
    }
}

/** A miniature of the app's editor card: chip, amount and a transaction row, all in the draft. */
@Composable
private fun AppearancePreview(
    controls: Boolean,
    keyboard: Boolean,
    onDismiss: () -> Unit,
) {
    val appearance = LocalAppearance.current
    val spacing = appearance.spacing
    val density = LocalUiDensity.current
    val number = remember {
        NumberFormat.getNumberInstance().apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = colorEditor,
        contentColor = colorOnEditor,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(spacing.gutter),
            verticalArrangement = Arrangement.spacedBy(4.dp + density.rowPadding),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.appearance_preview),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                PreviewChip(
                    text = stringResource(R.string.safe_to_spend_label),
                    container = MaterialTheme.colorScheme.secondaryContainer,
                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Spacer(Modifier.width(4.dp))
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.appearance_preview_hide),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(number.format(1250.50), style = MaterialTheme.typography.headlineMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                RowIcon(painterResource(R.drawable.ic_payment_card))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.appearance_preview_coffee),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "-${number.format(120.0)}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (controls) {
                var pressed by remember { mutableStateOf(false) }
                PrimaryAction(onClick = { pressed = !pressed }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (pressed) R.string.preview_pressed else R.string.preview_controls))
                }
            }
            if (keyboard) {
                // Mini keypad: same shape/height choices the real keyboard uses.
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val shape = previewKeyShape(appearance.keyShape)
                    val height = when (appearance.keyHeight) {
                        KeyboardKeyHeight.COMPACT -> 18.dp
                        KeyboardKeyHeight.DEFAULT -> 24.dp
                        KeyboardKeyHeight.TALL -> 30.dp
                    }
                    listOf("7", "8", "9", "0").forEachIndexed { index, label ->
                        Box(
                            Modifier
                                .weight(if (index == 3) 2f else 1f)
                                .heightIn(min = height)
                                .clip(shape)
                                .background(
                                    if (index == 3) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

private fun previewKeyShape(style: KeyboardKeyShape) = when (style) {
    KeyboardKeyShape.ROUNDED -> RoundedCornerShape(8.dp)
    KeyboardKeyShape.SQUARE -> RoundedCornerShape(2.dp)
    KeyboardKeyShape.PILL -> RoundedCornerShape(percent = 50)
}

@Composable
private fun PreviewChip(text: String, container: Color, content: Color) {
    Surface(shape = CircleShape, color = container, contentColor = content) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

private class AppearanceGroups(val open: Int, val toggle: (Int) -> Unit) {
    @Composable
    fun Panel(title: Int, icon: Int, summary: String, content: @Composable () -> Unit) {
        val expanded = open == title
        val state = stringResource(if (expanded) R.string.settings_expanded else R.string.settings_collapsed)
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().semantics { stateDescription = state }
                        .clickable(role = Role.Button) { toggle(title) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RowIcon(painterResource(icon))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(title), style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                        if (!expanded) {
                            Text(summary, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Icon(painterResource(R.drawable.ic_arrow_right), null,
                        Modifier.size(20.dp).rotate(if (expanded) 90f else 0f))
                }
                if (expanded) {
                    Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HorizontalDivider()
                        content()
                    }
                }
            }
        }
    }
}

@Composable
private fun styleName(style: ControlStyle) = stringResource(when (style) {
    ControlStyle.MATERIAL -> R.string.style_material
    ControlStyle.DARK -> R.string.style_dark
    ControlStyle.TONAL -> R.string.style_tonal
    ControlStyle.OUTLINE -> R.string.style_outline
})

@Composable
private fun Section(title: Int, supporting: Int? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(horizontal = 6.dp).semantics { heading() })
        content()
        if (supporting != null) {
            Text(
                stringResource(supporting),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OptionCard(content: @Composable () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(Modifier.padding(6.dp)) { content() }
    }
}

@Composable
private fun ChoiceRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

@Composable
private fun StyleGrid(
    selected: ControlStyle?,
    showIcon: Boolean,
    showButton: Boolean,
    choose: (ControlStyle) -> Unit,
) {
    ControlStyle.entries.chunked(2).forEach { styles ->
        ChoiceRow {
            styles.forEach { style ->
                ChoiceTile(style == selected, { choose(style) }, Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (showIcon) RowIcon(painterResource(R.drawable.ic_home), style)
                        if (showButton) {
                            val palette = style.palette()
                            Surface(
                                color = palette.fill, shape = CircleShape,
                                border = palette.stroke?.let { BorderStroke(1.dp, it) },
                            ) {
                                Icon(painterResource(R.drawable.ic_apply), null,
                                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp).size(18.dp),
                                    tint = palette.ink)
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(styleName(style), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** One segment of a choice row: ring + tinted container when selected, radio semantics always. */
@Composable
private fun ChoiceTile(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier.heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            content = content,
        )
    }
}

@Composable
private fun OptionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

@Composable
private fun ThemeChoices(current: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    OptionCard {
        ChoiceRow {
            listOf(
                ThemeMode.SYSTEM to R.string.theme_system,
                ThemeMode.LIGHT to R.string.theme_light,
                ThemeMode.NIGHT to R.string.theme_dark,
            ).forEach { (value, label) ->
                ChoiceTile(
                    selected = value == current,
                    onClick = { onSelect(value) },
                    modifier = Modifier.weight(1f),
                ) { OptionLabel(stringResource(label)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentChoices(current: Accent, dark: Boolean, onSelect: (Accent) -> Unit) {
    OptionCard {
        FlowRow(
            Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            listOf(
                Accent.SYSTEM to R.string.appearance_material_you,
                Accent.WHEAT to R.string.appearance_wheat,
                Accent.FOREST to R.string.appearance_forest,
                Accent.OCEAN to R.string.appearance_ocean,
                Accent.PLUM to R.string.appearance_plum,
            ).forEach { (value, label) ->
                AccentOption(value, label, dark, selected = value == current) { onSelect(value) }
            }
        }
    }
}

@Composable
private fun AccentOption(value: Accent, label: Int, dark: Boolean, selected: Boolean, onClick: () -> Unit) {
    val seed = value.seed
    val context = LocalContext.current
    // Material You has no single seed: preview the live wallpaper palette (Android 12+),
    // falling back to the accent-family wheel on older releases.
    val dynamicPrimary = if (seed == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        remember(dark) {
            val scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            scheme.primary
        }
    } else {
        null
    }
    val wheel = remember {
        Brush.sweepGradient(
            listOf(
                colorSeed,
                Accent.FOREST.seed ?: colorSeed,
                Accent.OCEAN.seed ?: colorSeed,
                Accent.PLUM.seed ?: colorSeed,
                colorSeed,
            ),
        )
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.clip(MaterialTheme.shapes.medium)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 6.dp),
    ) {
        Box(
            modifier = Modifier.size(48.dp)
                .border(
                    width = 2.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    shape = CircleShape,
                )
                .padding(5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.fillMaxSize().then(
                    when {
                        seed != null -> Modifier.background(seed, CircleShape)
                        dynamicPrimary != null -> Modifier.background(dynamicPrimary, CircleShape)
                        else -> Modifier.background(wheel, CircleShape)
                    },
                ),
            )
            if (selected) {
                Icon(
                    painterResource(R.drawable.ic_apply),
                    contentDescription = null,
                    tint = when {
                        seed != null -> profileInk(seed)
                        dynamicPrimary != null -> profileInk(dynamicPrimary)
                        else -> Color.White
                    },
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FontChoices(current: AppFont, onSelect: (AppFont) -> Unit) {
    val context = LocalContext.current
    OptionCard {
        ChoiceRow {
            listOf(
                AppFont.MANROPE to R.string.appearance_manrope,
                AppFont.SYSTEM to R.string.theme_system,
                AppFont.SERIF to R.string.appearance_serif,
            ).forEach { (value, label) ->
                val family = remember(context, value) { appFontFamily(context, value, 500) }
                ChoiceTile(
                    selected = value == current,
                    onClick = { onSelect(value) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        stringResource(R.string.appearance_font_sample),
                        fontFamily = family,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                    )
                    Text(
                        stringResource(label),
                        fontFamily = family,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SizeChoices(current: TextSize, onSelect: (TextSize) -> Unit) {
    OptionCard {
        ChoiceRow {
            listOf(
                TextSize.SMALL to R.string.appearance_small,
                TextSize.DEFAULT to R.string.appearance_default,
                TextSize.LARGE to R.string.appearance_large,
            ).forEach { (value, label) ->
                ChoiceTile(
                    selected = value == current,
                    onClick = { onSelect(value) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        stringResource(R.string.appearance_font_sample),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = (16 * value.scale).sp,
                            lineHeight = (20 * value.scale).sp,
                        ),
                        maxLines = 1,
                    )
                    OptionLabel(stringResource(label))
                }
            }
        }
    }
}

@Composable
private fun SpacingChoices(current: LayoutSpacing, onSelect: (LayoutSpacing) -> Unit) {
    OptionCard {
        ChoiceRow {
            listOf(
                LayoutSpacing.COMPACT to R.string.appearance_compact,
                LayoutSpacing.STANDARD to R.string.appearance_default,
                LayoutSpacing.ROOMY to R.string.appearance_roomy,
            ).forEach { (value, label) ->
                ChoiceTile(
                    selected = value == current,
                    onClick = { onSelect(value) },
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(value.gap),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.height(14.dp),
                    ) {
                        repeat(3) {
                            Box(
                                Modifier.size(4.dp)
                                    .background(LocalContentColor.current, CircleShape),
                            )
                        }
                    }
                    OptionLabel(stringResource(label))
                }
            }
        }
    }
}

@Composable
private fun CornerChoices(current: CornerStyle, onSelect: (CornerStyle) -> Unit) {
    OptionCard {
        ChoiceRow {
            listOf(
                CornerStyle.SHARP to R.string.appearance_corner_sharp,
                CornerStyle.DEFAULT to R.string.appearance_default,
                CornerStyle.ROUNDED to R.string.appearance_corner_rounded,
            ).forEach { (value, label) ->
                ChoiceTile(
                    selected = value == current,
                    onClick = { onSelect(value) },
                    modifier = Modifier.weight(1f),
                ) {
                    val radius = when (value) {
                        CornerStyle.SHARP -> 2.dp
                        CornerStyle.DEFAULT -> 6.dp
                        CornerStyle.ROUNDED -> 12.dp
                    }
                    Box(
                        Modifier.size(18.dp)
                            .background(LocalContentColor.current, RoundedCornerShape(radius)),
                    )
                    OptionLabel(stringResource(label))
                }
            }
        }
    }
}

@Composable
private fun KeyShapeChoices(current: KeyboardKeyShape, onSelect: (KeyboardKeyShape) -> Unit) {
    OptionCard {
        ChoiceRow {
            listOf(
                KeyboardKeyShape.ROUNDED to R.string.appearance_key_shape_rounded,
                KeyboardKeyShape.SQUARE to R.string.appearance_key_shape_square,
                KeyboardKeyShape.PILL to R.string.appearance_key_shape_pill,
            ).forEach { (value, label) ->
                ChoiceTile(
                    selected = value == current,
                    onClick = { onSelect(value) },
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        Modifier.size(18.dp)
                            .background(LocalContentColor.current, previewKeyShape(value)),
                    )
                    OptionLabel(stringResource(label))
                }
            }
        }
    }
}

@Composable
private fun KeyHeightChoices(current: KeyboardKeyHeight, onSelect: (KeyboardKeyHeight) -> Unit) {
    OptionCard {
        ChoiceRow {
            listOf(
                KeyboardKeyHeight.COMPACT to R.string.appearance_compact,
                KeyboardKeyHeight.DEFAULT to R.string.appearance_default,
                KeyboardKeyHeight.TALL to R.string.appearance_tall,
            ).forEach { (value, label) ->
                ChoiceTile(
                    selected = value == current,
                    onClick = { onSelect(value) },
                    modifier = Modifier.weight(1f),
                ) {
                    Box(Modifier.height(14.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.fillMaxWidth(0.55f)
                                .height(
                                    when (value) {
                                        KeyboardKeyHeight.COMPACT -> 5.dp
                                        KeyboardKeyHeight.DEFAULT -> 9.dp
                                        KeyboardKeyHeight.TALL -> 13.dp
                                    },
                                )
                                .background(LocalContentColor.current, MaterialTheme.shapes.small),
                        )
                    }
                    OptionLabel(stringResource(label))
                }
            }
        }
    }
}

@Composable
private fun IslandSizeChoices(current: DynamicIslandSize, onSelect: (DynamicIslandSize) -> Unit) {
    OptionCard {
        ChoiceRow {
            listOf(
                Triple(DynamicIslandSize.SMALL, R.string.appearance_small, 22),
                Triple(DynamicIslandSize.DEFAULT, R.string.appearance_default, 30),
                Triple(DynamicIslandSize.LARGE, R.string.appearance_large, 38),
            ).forEach { (value, label, width) ->
                ChoiceTile(
                    selected = value == current,
                    onClick = { onSelect(value) },
                    modifier = Modifier.weight(1f),
                ) {
                    Box(Modifier.height(14.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.width(width.dp).height(9.dp)
                                .background(LocalContentColor.current, CircleShape),
                        )
                    }
                    OptionLabel(stringResource(label))
                }
            }
        }
    }
}

@Composable
private fun IslandShapeChoices(current: DynamicIslandShape, onSelect: (DynamicIslandShape) -> Unit) {
    OptionCard {
        ChoiceRow {
            listOf(
                DynamicIslandShape.PILL to R.string.appearance_key_shape_pill,
                DynamicIslandShape.ROUNDED to R.string.appearance_key_shape_rounded,
                DynamicIslandShape.SQUARE to R.string.appearance_key_shape_square,
            ).forEach { (value, label) ->
                ChoiceTile(
                    selected = value == current,
                    onClick = { onSelect(value) },
                    modifier = Modifier.weight(1f),
                ) {
                    val shape = when (value) {
                        DynamicIslandShape.PILL -> CircleShape
                        DynamicIslandShape.ROUNDED -> RoundedCornerShape(5.dp)
                        DynamicIslandShape.SQUARE -> RoundedCornerShape(2.dp)
                    }
                    Box(
                        Modifier.width(26.dp).height(10.dp)
                            .background(LocalContentColor.current, shape),
                    )
                    Spacer(Modifier.height(4.dp))
                    OptionLabel(stringResource(label))
                }
            }
        }
    }
}

@Composable
private fun IslandLocationChoices(
    current: DynamicIslandLocation,
    onSelect: (DynamicIslandLocation) -> Unit,
) {
    OptionCard {
        ChoiceRow {
            listOf(
                DynamicIslandLocation.TOP_START to R.string.appearance_island_location_left,
                DynamicIslandLocation.TOP_CENTER to R.string.appearance_island_location_center,
                DynamicIslandLocation.TOP_END to R.string.appearance_island_location_right,
            ).forEach { (value, label) ->
                ChoiceTile(
                    selected = value == current,
                    onClick = { onSelect(value) },
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        Modifier.width(42.dp).height(16.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(LocalContentColor.current.copy(alpha = 0.16f)),
                    ) {
                        Row(
                            Modifier.fillMaxSize().padding(horizontal = 3.dp),
                            horizontalArrangement = when (value) {
                                DynamicIslandLocation.TOP_START -> Arrangement.Start
                                DynamicIslandLocation.TOP_CENTER -> Arrangement.Center
                                DynamicIslandLocation.TOP_END -> Arrangement.End
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.width(15.dp).height(6.dp)
                                    .background(LocalContentColor.current, CircleShape),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    OptionLabel(stringResource(label))
                }
            }
        }
    }
}

@Composable
private fun DensityChoices(current: UiDensity, onSelect: (UiDensity) -> Unit) {
    OptionCard {
        ChoiceRow {
            listOf(
                UiDensity.COMPACT to R.string.appearance_compact,
                UiDensity.DEFAULT to R.string.appearance_default,
                UiDensity.COMFORTABLE to R.string.appearance_comfortable,
            ).forEach { (value, label) ->
                ChoiceTile(
                    selected = value == current,
                    onClick = { onSelect(value) },
                    modifier = Modifier.weight(1f),
                ) {
                    Box(Modifier.height(14.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.fillMaxWidth(0.55f)
                                .height(
                                    when (value) {
                                        UiDensity.COMPACT -> 5.dp
                                        UiDensity.DEFAULT -> 9.dp
                                        UiDensity.COMFORTABLE -> 13.dp
                                    },
                                )
                                .background(LocalContentColor.current, MaterialTheme.shapes.small),
                        )
                    }
                    OptionLabel(stringResource(label))
                }
            }
        }
    }
}

@Composable
private fun ToggleSection(
    title: Int,
    supporting: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.semantics { heading() },
        )
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(supporting),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = checked, onCheckedChange = null)
            }
        }
    }
}
