package com.danilkinkin.buckwheat.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
    ordered.forEachIndexed { index, key ->
        val visible = config.isVisible(key)
        Surface(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .toggleable(
                                value = visible,
                                role = Role.Switch,
                                onValueChange = { save(config.withVisibility(key, it)) },
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(labelFor(key)),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Switch(checked = visible, onCheckedChange = null)
                    }
                    val cardLabel = stringResource(labelFor(key))
                    val moveUpLabel = stringResource(R.string.tools_move_up)
                    val moveDownLabel = stringResource(R.string.tools_move_down)
                    TextButton(
                        enabled = index > 0,
                        onClick = { save(config.move(key, -1)) },
                        modifier = Modifier.semantics { contentDescription = "$moveUpLabel: $cardLabel" },
                    ) {
                        Text(moveUpLabel)
                    }
                    TextButton(
                        enabled = index < ordered.lastIndex,
                        onClick = { save(config.move(key, 1)) },
                        modifier = Modifier.semantics { contentDescription = "$moveDownLabel: $cardLabel" },
                    ) {
                        Text(moveDownLabel)
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val full = key in config.fullScreen
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .toggleable(
                                value = full,
                                role = Role.Switch,
                                onValueChange = { save(config.withFullScreen(key, it)) },
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.tools_fullscreen_toggle),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Switch(checked = full, onCheckedChange = null)
                    }
                    TextButton(onClick = { cycleCard = if (cycleCard == key) null else key }) {
                        Text(stringResource(R.string.tools_period_picker))
                    }
                }
                if (cycleCard == key) {
                    PeriodCyclePicker(
                        value = config.cycleFor(key),
                        onChange = { save(config.withCycle(key, it)) },
                        modifier = Modifier.padding(top = 8.dp),
                    )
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
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(goal.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = pinned, onCheckedChange = null)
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
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(account.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = pinned, onCheckedChange = null)
            }
        }
    }
}
