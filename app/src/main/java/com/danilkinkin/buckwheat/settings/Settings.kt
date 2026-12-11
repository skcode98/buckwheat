package com.danilkinkin.buckwheat.settings

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.BuildConfig
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.agent.settings.LOCAL_AI_SETTINGS_SHEET
import com.danilkinkin.buckwheat.capture.PENDING_CAPTURES_SHEET
import com.danilkinkin.buckwheat.capture.PendingCapturesViewModel
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.data.AppLockViewModel
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.patterns.PATTERN_INSIGHTS_SHEET
import com.danilkinkin.buckwheat.screenshotimport.SCREENSHOT_IMPORT_SHEET
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.wallet.rememberImportCSV
import com.danilkinkin.buckwheat.statementimport.rememberImportStatement
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.base.ProfileAvatar
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.launch

const val SETTINGS_SHEET = "settings"

@Composable
private fun SettingsSection(title: String, icon: Painter? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = if (icon == null) 0.dp else 12.dp),
        )
    }
}

@Composable
fun Settings(
    appViewModel: AppViewModel = hiltViewModel(),
    appLockViewModel: AppLockViewModel = hiltViewModel(),
    pendingCapturesViewModel: PendingCapturesViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    onTriedWidget: () -> Unit = {},
    activityResultRegistryOwner: androidx.activity.result.ActivityResultRegistryOwner? = null,
) {
    val context = LocalContext.current
    val settingsRepo = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()
    val pendingCaptureCount by pendingCapturesViewModel.count.collectAsStateWithLifecycle()
    val multiAccountEnabled by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()
    // Stable Flow instance: recreating it per recomposition restarts collection at ""
    // and resets the draft mid-typing. Draft is null until the user edits, so saving a
    // keystroke (which updates profileName) never resets the field under the cursor.
    val profileNameFlow = remember { settingsRepo.getProfileName() }
    val profileName by profileNameFlow.collectAsStateWithLifecycle(initialValue = "")
    var profileDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var settingsQuery by rememberSaveable { mutableStateOf("") }
    fun visible(vararg titles: String): Boolean =
        settingsQuery.isBlank() || titles.any { it.contains(settingsQuery, ignoreCase = true) }
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = navigationBarHeight)
            ) {
                OutlinedTextField(
                    value = settingsQuery,
                    onValueChange = { settingsQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    shape = MaterialTheme.shapes.large,
                    placeholder = { Text(stringResource(R.string.settings_search_hint)) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_search),
                            contentDescription = null,
                        )
                    },
                    singleLine = true,
                )

                // Profile details stay local to this device.
                if (visible(stringResource(R.string.settings_profile_title), stringResource(R.string.settings_profile_name))) {
                    SettingsSection(stringResource(R.string.settings_profile_title))
                    val headerName = (profileDraft ?: profileName).trim()
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 4.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                ProfileAvatar(
                                    name = headerName,
                                    size = 64.dp,
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 16.dp),
                                ) {
                                    Text(
                                        text = headerName.ifBlank {
                                            stringResource(R.string.settings_profile_title)
                                        },
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.padding(top = 8.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.profile_on_device),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = profileDraft ?: profileName,
                                onValueChange = {
                                    profileDraft = it
                                    scope.launch { settingsRepo.setProfileName(it) }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 16.dp),
                                shape = MaterialTheme.shapes.large,
                                label = { Text(stringResource(R.string.settings_profile_name)) },
                                supportingText = {
                                    Text(stringResource(R.string.settings_profile_name_desc))
                                },
                                placeholder = { Text(stringResource(R.string.settings_profile_name_hint)) },
                                singleLine = true,
                            )
                        }
                    }
                }

                // Appearance
                if (visible(stringResource(R.string.settings_section_appearance), stringResource(R.string.theme_label), stringResource(R.string.locale_label), stringResource(R.string.round_values_title), stringResource(R.string.app_lock_title))) {
                    SettingsSection(stringResource(R.string.settings_section_appearance), painterResource(R.drawable.ic_settings))
                }
                if (visible(stringResource(R.string.theme_label))) ThemeSwitcher()
                if (visible(stringResource(R.string.locale_label))) LangSwitcher()
                if (visible(stringResource(R.string.round_values_title))) RoundValuesSetting()
                if (visible(stringResource(R.string.app_lock_title))) AppLockSetting(viewModel = appLockViewModel)

                // Budget & cycle (core)
                if (visible(stringResource(R.string.settings_section_budget), stringResource(R.string.past_periods_title), stringResource(R.string.multi_account_title), stringResource(R.string.accounts_title), stringResource(R.string.category_caps_title), stringResource(R.string.goals_title))) {
                    SettingsSection(stringResource(R.string.settings_section_budget), painterResource(R.drawable.ic_balance_wallet))
                }
                if (visible(stringResource(R.string.past_periods_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_analytics), text = stringResource(R.string.past_periods_title), endIcon = painterResource(R.drawable.ic_arrow_right), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(PAST_PERIODS_SHEET)) })
                }
                if (visible(stringResource(R.string.multi_account_title))) {
                    Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(text = stringResource(R.string.multi_account_title), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Switch(checked = multiAccountEnabled, onCheckedChange = { spendsViewModel.setMultiAccountEnabled(it) })
                        }
                        Text(text = stringResource(R.string.multi_account_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                if (multiAccountEnabled && visible(stringResource(R.string.accounts_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_currency), text = stringResource(R.string.accounts_title), endIcon = painterResource(R.drawable.ic_arrow_right), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(ACCOUNTS_SHEET)) })
                }
                if (visible(stringResource(R.string.category_caps_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_money), text = stringResource(R.string.category_caps_title), endIcon = painterResource(R.drawable.ic_arrow_right), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(CATEGORY_CAPS_SHEET)) })
                }
                if (visible(stringResource(R.string.goals_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_balance_wallet), text = stringResource(R.string.goals_title), endIcon = painterResource(R.drawable.ic_arrow_right), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(GOALS_SHEET)) })
                }

                // Tracking & tools
                if (visible(stringResource(R.string.settings_section_tracking), stringResource(R.string.notifications_title), stringResource(R.string.voice_widget_design_title), stringResource(R.string.bubble_setting_title), stringResource(R.string.category_widget_design_title), stringResource(R.string.tags_management_title), stringResource(R.string.categories_management_title), stringResource(R.string.recurring_payments_title))) {
                    SettingsSection(stringResource(R.string.settings_section_tracking), painterResource(R.drawable.ic_widgets))
                }
                if (visible(stringResource(R.string.notifications_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_notifications), text = stringResource(R.string.notifications_title), endIcon = painterResource(R.drawable.ic_arrow_right), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(NOTIFICATIONS_SHEET)) })
                }
                if (visible(stringResource(R.string.voice_widget_design_title))) VoiceWidgetDesignSetting(appViewModel = appViewModel)
                if (visible(stringResource(R.string.bubble_setting_title))) BubbleOverlaySetting()
                if (visible(stringResource(R.string.category_widget_design_title))) CategoryWidgetDesignSetting(appViewModel = appViewModel)
                if (visible(stringResource(R.string.home_widgets_label))) {
                    TryWidget(onTried = { onTriedWidget() })
                }
                if (visible(stringResource(R.string.tags_management_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_label), text = stringResource(R.string.tags_management_title), endIcon = painterResource(R.drawable.ic_arrow_right), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(TAGS_MANAGEMENT_SHEET)) })
                }
                if (visible(stringResource(R.string.categories_management_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_label), text = stringResource(R.string.categories_management_title), endIcon = painterResource(R.drawable.ic_arrow_right), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(CATEGORIES_MANAGEMENT_SHEET)) })
                }
                if (visible(stringResource(R.string.recurring_payments_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_autorenew), text = stringResource(R.string.recurring_payments_title), endIcon = painterResource(R.drawable.ic_arrow_right), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(RECURRING_PAYMENTS_SHEET)) })
                }

                // Auto-capture (Play-safe, notification-only)
                if (visible(stringResource(R.string.settings_section_capture), stringResource(R.string.notification_auto_capture_title), stringResource(R.string.pending_captures_title))) {
                    SettingsSection(stringResource(R.string.settings_section_capture), painterResource(R.drawable.ic_notifications))
                }
                if (visible(stringResource(R.string.notification_auto_capture_title))) {
                    NotificationAutoCaptureSetting()
                }
                if (visible(stringResource(R.string.pending_captures_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_notifications), text = stringResource(R.string.pending_captures_title), endCaption = pendingCaptureCount.takeIf { it > 0 }?.toString(), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(PENDING_CAPTURES_SHEET)) }, endIcon = painterResource(R.drawable.ic_arrow_right))
                }

                // AI (optional)
                if (visible(stringResource(R.string.settings_section_ai), stringResource(R.string.ai_intelligence_title), stringResource(R.string.voice_ai_title), stringResource(R.string.ai_insight_title), stringResource(R.string.local_ai_title), stringResource(R.string.patterns_title))) {
                    SettingsSection(stringResource(R.string.settings_section_ai), painterResource(R.drawable.ic_comment))
                }
                if (visible(stringResource(R.string.ai_intelligence_title))) {
                    AiIntelligenceSetting()
                }
                if (visible(stringResource(R.string.voice_ai_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_mic), text = stringResource(R.string.voice_ai_title), endIcon = painterResource(R.drawable.ic_arrow_right), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(VOICE_AI_SETTINGS_SHEET)) })
                }
                if (visible(stringResource(R.string.ai_insight_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_analytics), text = stringResource(R.string.ai_insight_title), endIcon = painterResource(R.drawable.ic_arrow_right), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(AI_INSIGHT_SHEET)) })
                }
                if (visible(stringResource(R.string.local_ai_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_analytics), text = stringResource(R.string.local_ai_title), endIcon = painterResource(R.drawable.ic_arrow_right), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(LOCAL_AI_SETTINGS_SHEET)) })
                }
                if (visible(stringResource(R.string.patterns_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_equalizer), text = stringResource(R.string.patterns_title), endIcon = painterResource(R.drawable.ic_arrow_right), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(PATTERN_INSIGHTS_SHEET)) })
                }

                // Data & About
                if (visible(stringResource(R.string.settings_section_data), stringResource(R.string.search_history_title), stringResource(R.string.import_csv), stringResource(R.string.screenshot_import_title), stringResource(R.string.statement_import_title), stringResource(R.string.backup_data), stringResource(R.string.restore_backup))) {
                    SettingsSection(stringResource(R.string.settings_section_data), painterResource(R.drawable.ic_file_download))
                }
                if (visible(stringResource(R.string.search_history_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_search), text = stringResource(R.string.search_history_title), endIcon = painterResource(R.drawable.ic_arrow_right), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(SEARCH_HISTORY_SHEET)) })
                }
                val importCSV = rememberImportCSV()
                if (visible(stringResource(R.string.import_csv))) {
                    TextRow(icon = painterResource(R.drawable.ic_file_download), text = stringResource(R.string.import_csv), modifier = Modifier.clickable { importCSV() }, endIcon = painterResource(R.drawable.ic_arrow_right))
                }
                if (visible(stringResource(R.string.screenshot_import_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_file_download), text = stringResource(R.string.screenshot_import_title), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(SCREENSHOT_IMPORT_SHEET)) }, endIcon = painterResource(R.drawable.ic_arrow_right))
                }
                val importStatement = rememberImportStatement()
                if (visible(stringResource(R.string.statement_import_title))) {
                    TextRow(icon = painterResource(R.drawable.ic_file_download), text = stringResource(R.string.statement_import_title), modifier = Modifier.clickable { importStatement() }, endIcon = painterResource(R.drawable.ic_arrow_right))
                }
                if (visible(stringResource(R.string.backup_data), stringResource(R.string.restore_backup))) {
                    BackupRestoreSetting(activityResultRegistryOwner = activityResultRegistryOwner)
                }
                if (visible(stringResource(R.string.version))) {
                    TextRow(text = stringResource(R.string.version, BuildConfig.VERSION_NAME))
                }
                if (visible(stringResource(R.string.about), stringResource(R.string.description))) {
                    About(Modifier.padding(start = 16.dp, end = 16.dp))
                }
            }
        }
    }
}

@Preview(name = "Default")
@Composable
private fun PreviewDefault() {
    BuckwheatTheme {
        Settings()
    }
}

@Preview(name = "Night mode", uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun PreviewNightMode() {
    BuckwheatTheme {
        Settings()
    }
}
