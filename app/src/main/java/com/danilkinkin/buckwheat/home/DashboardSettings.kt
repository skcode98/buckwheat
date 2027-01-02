package com.danilkinkin.buckwheat.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.tools.DashboardConfig
import com.danilkinkin.buckwheat.tools.PeriodCyclePicker
import com.danilkinkin.buckwheat.tools.rememberDashboardConfig
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.settings.GoalsViewModel

internal enum class DashboardOption(val key: String, val default: Boolean, val label: Int) {
    Enabled("enabled", false, R.string.dashboard_title),
    Budget("budget", true, R.string.dashboard_budget),
    Highlights("highlights", true, R.string.dashboard_stats),
    Week("week", true, R.string.dashboard_week),
    Categories("categories", true, R.string.dashboard_categories),
    Trends("trends", true, R.string.dashboard_trends),
    Recent("recent", true, R.string.dashboard_recent),
    Goals("goals", true, R.string.goals_title),
    Tools("tools", true, R.string.dashboard_tools),
}

private fun labelFor(key: String): Int = DashboardOption.entries.firstOrNull { it.key == key }?.label
    ?: R.string.dashboard_tools

@Composable
internal fun dashboardOption(option: DashboardOption): Boolean {
    val (config, _) = rememberDashboardConfig()
    return when (option) {
        DashboardOption.Enabled -> config.enabled
        else -> config.isVisible(option.key)
    }
}

@Composable
internal fun DashboardSettings(
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    goalsViewModel: GoalsViewModel = hiltViewModel(),
) {
    val (config, save) = rememberDashboardConfig()
    val goals by goalsViewModel.goals.collectAsStateWithLifecycle()
    val accounts by spendsViewModel.accounts.collectAsStateWithLifecycle()
    var cycleCard by rememberSaveable { mutableStateOf<String?>(null) }

    ButtonRow(
        icon = painterResource(com.danilkinkin.buckwheat.R.drawable.ic_widgets),
        text = stringResource(R.string.dashboard_title),
        description = stringResource(R.string.dashboard_description),
        onClick = { save(config.copy(enabled = !config.enabled)) },
        endContent = {
            Switch(checked = config.enabled, onCheckedChange = null)
        },
    )
    if (!config.enabled) return

    Text(
        stringResource(R.string.tools_card_settings),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
    )

    val ordered = config.orderedKeys().filter { it != "enabled" }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ordered.forEachIndexed { index, key ->
            val visible = config.isVisible(key)
            val cardLabel = stringResource(labelFor(key))
            val full = key in config.fullScreen
            val customCycle = key in config.cycles
            val status = buildList {
                add(stringResource(if (visible) R.string.tools_card_status_visible else R.string.tools_card_status_hidden))
                if (full) add(stringResource(R.string.tools_card_status_fullscreen))
                if (customCycle) add(stringResource(R.string.tools_card_status_custom_cycle))
            }.joinToString(" · ")
            var menuOpen by rememberSaveable(key) { mutableStateOf(false) }
            val moveUpLabel = stringResource(R.string.tools_move_up)
            val moveDownLabel = stringResource(R.string.tools_move_down)

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = if (cycleCard == key) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
            ) {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.padding(start = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            IconButton(
                                enabled = index > 0,
                                onClick = { save(config.move(key, -1)) },
                                modifier = Modifier
                                    .size(36.dp)
                                    .semantics { contentDescription = "$moveUpLabel: $cardLabel" },
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_arrow_up),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(
                                enabled = index < ordered.lastIndex,
                                onClick = { save(config.move(key, 1)) },
                                modifier = Modifier
                                    .size(36.dp)
                                    .semantics { contentDescription = "$moveDownLabel: $cardLabel" },
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_arrow_down),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .toggleable(
                                    value = visible,
                                    role = Role.Switch,
                                    onValueChange = { save(config.withVisibility(key, it)) },
                                )
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                        ) {
                            Text(
                                cardLabel,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            Text(
                                status,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                        Switch(checked = visible, onCheckedChange = null)
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(
                                    painterResource(R.drawable.ic_more_vert),
                                    contentDescription = stringResource(R.string.tools_card_options),
                                )
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.tools_fullscreen_toggle)) },
                                    onClick = {
                                        save(config.withFullScreen(key, !full))
                                        menuOpen = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.tools_period_picker)) },
                                    onClick = {
                                        cycleCard = if (cycleCard == key) null else key
                                        menuOpen = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.tools_reset_card)) },
                                    onClick = {
                                        save(config.resetKey(key))
                                        if (cycleCard == key) cycleCard = null
                                        menuOpen = false
                                    },
                                )
                            }
                        }
                    }
                    if (cycleCard == key) {
                        PeriodCyclePicker(
                            value = config.cycleFor(key),
                            onChange = { save(config.withCycle(key, it)) },
                            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
                        )
                    }
                }
            }
        }
    }

    if (goals.isNotEmpty()) {
        Text(
            stringResource(R.string.tools_pinned_goals),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column {
                for (goal in goals) {
                    val pinned = goal.id in config.pinnedGoalIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = pinned,
                                role = Role.Switch,
                                onValueChange = { save(config.withPinnedGoal(goal.id, it)) },
                            )
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(goal.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = pinned, onCheckedChange = null)
                    }
                }
            }
        }
    }
    if (accounts.size > 1) {
        Text(
            stringResource(R.string.tools_pinned_accounts),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column {
                for (account in accounts) {
                    val pinned = account.id in config.pinnedAccountIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = pinned,
                                role = Role.Switch,
                                onValueChange = { save(config.withPinnedAccount(account.id, it)) },
                            )
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(account.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = pinned, onCheckedChange = null)
                    }
                }
            }
        }
    }
}
