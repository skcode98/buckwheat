package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.ui.PrimaryAction
import androidx.compose.ui.text.font.FontWeight

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.ProfileAvatar
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.base.profileAvatarIcons
import com.danilkinkin.buckwheat.base.profileBackgroundColors
import com.danilkinkin.buckwheat.base.profileInk
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.ProfileSettings
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.archivedWithoutActiveCopies
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.util.numberFormat
import java.math.BigDecimal
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import com.danilkinkin.buckwheat.ui.LocalAppearance
import java.io.IOException
import kotlinx.coroutines.launch

const val SETTINGS_PROFILE_SHEET = "settings.profile"

/**
 * Edit profile: name, picture and background colour as a draft. Save writes all three
 * in one DataStore edit; cancelling or swiping the sheet keeps the stored profile.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileEditorSheet(
    initial: ProfileSettings,
    onClose: () -> Unit,
    spendsViewModel: SpendsViewModel = hiltViewModel(),
) {
    val activeSpends by spendsViewModel.spends.collectAsStateWithLifecycle(emptyList())
    val archived by spendsViewModel.archivedTransactions.collectAsStateWithLifecycle()
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
    val stats = remember(activeSpends, archived) {
        // Archived periods keep copies of rows that may still be active: dedupe first.
        val archivedNoCopies = archivedWithoutActiveCopies(
            activeSpends,
            archived.map { it.toTransaction() },
        )
        buildProfileStats(
            archivedNoCopies + activeSpends.filter { it.type == TransactionType.SPENT },
        )
    }

    ProfileEditorContent(initial, onClose, stats, currency)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileEditorContent(
    initial: ProfileSettings,
    onClose: () -> Unit,
    stats: ProfileStats,
    currency: ExtendCurrency,
) {
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()
    val spacing = LocalAppearance.current.spacing
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var bio by rememberSaveable { mutableStateOf(initial.bio) }
    var avatarId by rememberSaveable { mutableIntStateOf(initial.avatarId) }
    var color by rememberSaveable { mutableIntStateOf(initial.backgroundColor) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    fun save() {
        if (saving) return
        saving = true
        failed = false
        scope.launch {
            try {
                repository.setProfile(
                    ProfileSettings(
                        name = name,
                        bio = bio,
                        avatarId = avatarId,
                        backgroundColor = color,
                    ),
                )
                onClose()
            } catch (_: IOException) {
                failed = true
            } finally {
                saving = false
            }
        }
    }

    Surface(Modifier.padding(top = LocalBottomSheetScrollState.current.topPadding)) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(bottom = LocalWindowInsets.current.calculateBottomPadding()),
        ) {
            SheetHeading(stringResource(R.string.settings_profile_edit))
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.gutter),
                verticalArrangement = Arrangement.spacedBy(spacing.gap),
            ) {
                ProfilePreview(name = name, avatarId = avatarId, color = color)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    label = { Text(stringResource(R.string.settings_profile_name)) },
                    supportingText = { Text(stringResource(R.string.settings_profile_name_desc)) },
                    placeholder = { Text(stringResource(R.string.settings_profile_name_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done,
                    ),
                )

                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it.take(120) },
                    label = { Text(stringResource(R.string.profile_bio)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    maxLines = 3,
                )
                SectionLabel(stringResource(R.string.settings_profile_picture))
                FlowRow(
                    modifier = Modifier.fillMaxWidth().selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                    verticalArrangement = Arrangement.spacedBy(spacing.gap),
                ) {
                    profileAvatarIcons.indices.forEach { index ->
                        Choice(
                            selected = avatarId == index,
                            label = if (index == 0) {
                                stringResource(R.string.settings_profile_avatar_initials_cd)
                            } else {
                                stringResource(R.string.settings_profile_avatar_cd, index)
                            },
                            onClick = { avatarId = index },
                        ) {
                            ProfileAvatar(
                                name = name,
                                avatarId = index,
                                backgroundColor = color,
                                size = TILE,
                                initialsStyle = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                }

                SectionLabel(stringResource(R.string.settings_profile_background))
                FlowRow(
                    modifier = Modifier.fillMaxWidth().selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.gap),
                    verticalArrangement = Arrangement.spacedBy(spacing.gap),
                ) {
                    profileBackgroundColors.forEachIndexed { index, swatch ->
                        Choice(
                            selected = color == swatch,
                            label = if (swatch == 0) {
                                stringResource(R.string.settings_profile_theme_color_cd)
                            } else {
                                stringResource(R.string.settings_profile_color_cd, index)
                            },
                            onClick = { color = swatch },
                        ) {
                            ColorSwatch(color = swatch, selected = color == swatch)
                        }
                    }
                }
                ProfileStatsSection(stats = stats, currency = currency)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (failed) {
                Text(
                    text = stringResource(R.string.settings_profile_save_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = spacing.gutter, vertical = 8.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onClose, enabled = !saving) {
                    Text(stringResource(R.string.cancel))
                }
                PrimaryAction(
                    onClick = ::save,
                    enabled = !saving,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.settings_profile_save))
                }
            }
        }
    }
}

/** The avatar live preview with the name and the privacy promise the card repeats. */
@Composable
private fun ProfilePreview(name: String, avatarId: Int, color: Int) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ProfileAvatar(
            name = name,
            avatarId = avatarId,
            backgroundColor = color,
            size = 80.dp,
            initialsStyle = MaterialTheme.typography.headlineLarge,
        )
        Text(
            text = name.ifBlank { stringResource(R.string.settings_profile_title) },
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
        )
        ProfilePrivacyChip()
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        modifier = Modifier.fillMaxWidth().semantics { heading() },
    )
}

/** A round option with a primary ring when it is the current pick. */
@Composable
private fun Choice(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .border(RING, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(RING + 2.dp),
    ) {
        content()
    }
}

@Composable
private fun ColorSwatch(color: Int, selected: Boolean) {
    val swatch = if (color == 0) MaterialTheme.colorScheme.primaryContainer else Color(color)
    val ink = if (color == 0) MaterialTheme.colorScheme.onPrimaryContainer else profileInk(swatch)
    Box(
        modifier = Modifier.size(TILE).background(swatch, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_apply),
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** All-time summary under the profile editors: tenure, totals and the top threes. */
@Composable
private fun ProfileStatsSection(stats: ProfileStats, currency: ExtendCurrency) {
    val context = LocalContext.current
    fun money(value: BigDecimal): String = numberFormat(context, value, currency, exact = true)
    val dateFormatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val monthFormatter = remember { DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault()) }

    SectionLabel(stringResource(R.string.profile_stats_title))
    val memberSince = stats.memberSince
    if (memberSince == null) {
        Text(
            text = stringResource(R.string.profile_stats_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    StatRow(stringResource(R.string.profile_stats_member_since), dateFormatter.format(memberSince))
    StatRow(stringResource(R.string.profile_stats_days), stats.daysManaged.toString())
    StatRow(stringResource(R.string.profile_stats_total), money(stats.totalSpend))
    stats.topCategory?.let { (key, total) ->
        val label = when (key) {
            is com.danilkinkin.buckwheat.data.categories.CategoryKey.BuiltIn ->
                stringResource(key.category.labelRes)
            is com.danilkinkin.buckwheat.data.categories.CategoryKey.Custom -> key.name
        }
        StatRow(
            stringResource(R.string.profile_stats_top_category),
            listOf(label, money(total)).joinToString(" · "),
        )
    }
    stats.biggestSpend?.let { biggest ->
        val value = listOfNotNull(
            biggest.label.ifBlank { null },
            money(biggest.amount),
            dateFormatter.format(biggest.date),
        ).joinToString(" · ")
        StatRow(stringResource(R.string.profile_stats_biggest), value)
    }
    if (stats.topItems.isNotEmpty()) {
        Text(
            text = stringResource(R.string.profile_stats_top_items),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        stats.topItems.forEachIndexed { index, item ->
            StatRow("${index + 1}. ${item.label}", money(item.total))
        }
    }
    if (stats.topMonths.isNotEmpty()) {
        Text(
            text = stringResource(R.string.profile_stats_top_months),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        stats.topMonths.forEach { (month: YearMonth, total) ->
            StatRow(monthFormatter.format(month.atDay(1)), money(total))
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
        )
    }
}

/** Every option, picture or colour, is a full 48dp target inside its ring. */
private val TILE = 48.dp
private val RING = 2.dp
