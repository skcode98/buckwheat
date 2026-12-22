package com.danilkinkin.buckwheat.settings

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.BuildConfig
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.agent.settings.AGENT_CHAT_SHEET
import com.danilkinkin.buckwheat.wallet.DEFAULT_RECALC_BUDGET_CHOOSER
import com.danilkinkin.buckwheat.agent.settings.LOCAL_AI_SETTINGS_SHEET
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.ProfileSettings
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.capture.CAPTURE_LOG_SHEET
import com.danilkinkin.buckwheat.capture.PENDING_CAPTURES_SHEET
import com.danilkinkin.buckwheat.capture.PendingCapturesViewModel
import com.danilkinkin.buckwheat.data.AppLockViewModel
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.di.CAPTURE_RETENTION_DEFAULT_DAYS
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.patterns.PATTERN_INSIGHTS_SHEET
import com.danilkinkin.buckwheat.screenshotimport.SCREENSHOT_IMPORT_SHEET
import com.danilkinkin.buckwheat.statementimport.rememberImportStatement
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.wallet.CURRENCY_EDITOR
import com.danilkinkin.buckwheat.wallet.WALLET_SHEET
import com.danilkinkin.buckwheat.wallet.rememberImportCSV
import kotlinx.coroutines.launch

const val SETTINGS_SHEET = "settings"
const val SETTINGS_SECTION_SHEET = "settingsSection"

// One entry per group on the main Settings page. Each group opens its own page
// (SETTINGS_SECTION_SHEET) so the hierarchy behaves like the system Settings app
// instead of one long expanding list.
enum class SettingsSection(
    val key: String,
    @StringRes val title: Int,
    @StringRes val summary: Int,
    @DrawableRes val icon: Int,
) {
    PREFERENCES("preferences", R.string.settings_preferences, R.string.settings_preferences_desc, R.drawable.ic_settings),
    FEEDBACK("feedback", R.string.settings_section_feedback, R.string.settings_feedback_desc, R.drawable.ic_keyboard),
    BUDGET("budget", R.string.settings_section_budget, R.string.settings_budget_desc, R.drawable.ic_balance_wallet),
    ACCOUNTS("accounts", R.string.settings_section_accounts, R.string.settings_accounts_desc, R.drawable.ic_currency),
    CAPTURE("capture", R.string.settings_section_capture, R.string.settings_capture_desc, R.drawable.ic_widgets),
    AI("ai", R.string.settings_section_ai, R.string.settings_ai_desc, R.drawable.ic_comment),
    DATA("data", R.string.settings_section_data, R.string.settings_data_desc, R.drawable.ic_file_download),
    APPEARANCE("appearance", R.string.settings_section_appearance, R.string.settings_appearance_desc, R.drawable.ic_dark_mode),
    PERMISSIONS("permissions", R.string.settings_section_permissions, R.string.settings_permissions_desc, R.drawable.ic_settings),
    ABOUT("about", R.string.settings_section_about, R.string.settings_about_desc, R.drawable.ic_info),
    ;

    companion object {
        fun fromKey(key: String?): SettingsSection? = entries.firstOrNull { it.key == key }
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
    section: SettingsSection? = null,
    onBack: () -> Unit = {},
) {
    val context = LocalContext.current
    val settingsRepo = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()
    val pendingCaptureCount by pendingCapturesViewModel.count.collectAsStateWithLifecycle()
    val multiAccountEnabled by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()
    val autoCaptureEnabled by remember { settingsRepo.isNotificationAutoCaptureEnabled() }
        .collectAsStateWithLifecycle(initialValue = false)
    val captureRetentionDays by remember { settingsRepo.getCaptureRetentionDays() }
        .collectAsStateWithLifecycle(initialValue = CAPTURE_RETENTION_DEFAULT_DAYS)
    var listenerEnabled by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    LaunchedEffect(Unit) {
        listenerEnabled = isNotificationListenerEnabled(context)
    }
    val profileFlow = remember { settingsRepo.getProfile() }
    val profile by profileFlow.collectAsStateWithLifecycle(initialValue = ProfileSettings())
    var settingsQuery by rememberSaveable { mutableStateOf("") }
    // A section page reuses the exact group content by pinning the query to the
    // section title; the search field stays hidden there.
    val effectiveQuery = section?.let { stringResource(it.title) } ?: settingsQuery
    fun visible(vararg titles: String): Boolean =
        effectiveQuery.isBlank() || titles.any { it.contains(effectiveQuery.trim(), ignoreCase = true) }
    val spacing = LocalAppearance.current.spacing
    val importCSV = rememberImportCSV()
    val importStatement = rememberImportStatement()

    @Composable
    fun OpenRow(icon: Int, label: Int, destination: String) {
        ButtonRow(
            icon = painterResource(icon),
            text = stringResource(label),
            endIcon = painterResource(R.drawable.ic_arrow_right),
            onClick = { appViewModel.openSheet(PathState(destination)) },
        )
    }

    @Composable
    fun Group(group: SettingsSection, rows: @Composable (Boolean) -> Unit) {
        if (section != null && section != group) return
        val label = stringResource(group.title)
        val showContent = section != null || settingsQuery.isNotBlank()
        SettingsGroup(
            title = label,
            summary = stringResource(group.summary),
            icon = group.icon,
            searching = showContent,
            onOpen = {
                appViewModel.openSheet(
                    PathState(SETTINGS_SECTION_SHEET, mapOf("section" to group.key)),
                )
            },
        ) {
            rows(if (showContent) visible(label) else true)
        }
    }

    val localBottomSheetScrollState = LocalBottomSheetScrollState.current

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            if (section == null) {
                SheetHeading(stringResource(R.string.settings_title))
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                    Text(
                        text = stringResource(section.title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = spacing.gutter, vertical = spacing.gap),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(spacing.gap),
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = navigationBarHeight)
            ) {
                if (section == null) {
                    OutlinedTextField(
                        value = settingsQuery,
                        onValueChange = { settingsQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.gutter, vertical = spacing.gap),
                        shape = MaterialTheme.shapes.large,
                        placeholder = { Text(stringResource(R.string.settings_search_hint)) },
                        trailingIcon = {
                            if (settingsQuery.isNotEmpty()) {
                                IconButton(onClick = { settingsQuery = "" }) {
                                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear_search_query))
                                }
                            }
                        },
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
                        ProfileSummary(profile) {
                            appViewModel.openSheet(
                                PathState(
                                    SETTINGS_PROFILE_SHEET,
                                    args = mapOf(
                                        "name" to profile.name,
                                        "avatarId" to profile.avatarId,
                                        "color" to profile.backgroundColor,
                                    ),
                                ),
                            )
                        }
                    }
                }

                Group(SettingsSection.PREFERENCES) { showAll ->
                    if (showAll || visible(stringResource(R.string.locale_label))) LangSwitcher()
                    if (showAll || visible(stringResource(R.string.settings_landing_screen_title))) LandingScreenSetting()
                    if (showAll || visible(stringResource(R.string.round_values_title))) RoundValuesSetting()
                    if (showAll || visible(stringResource(R.string.blur_amounts_title))) BlurAmountsSetting()
                    if (showAll || visible(stringResource(R.string.backup_default_privacy_title))) BackupPrivacyModeSetting()
                    if (showAll || visible(stringResource(R.string.money_format_title))) {
                        OpenRow(R.drawable.ic_currency, R.string.money_format_title, MONEY_FORMAT_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.cards_settings_title))) {
                        OpenRow(R.drawable.ic_widgets, R.string.cards_settings_title, CARDS_SETTINGS_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.app_lock_title))) AppLockSetting(viewModel = appLockViewModel)
                    if (showAll || visible(stringResource(R.string.search_history_title))) {
                        OpenRow(R.drawable.ic_search, R.string.search_history_title, SEARCH_HISTORY_SHEET)
                    }
                }

                Group(SettingsSection.FEEDBACK) {
                    FeedbackSettings()
                }

                Group(SettingsSection.BUDGET) { showAll ->
                    if (showAll || visible(stringResource(R.string.wallet_title))) {
                        OpenRow(R.drawable.ic_balance_wallet, R.string.wallet_title, WALLET_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.past_periods_title))) {
                        OpenRow(R.drawable.ic_analytics, R.string.past_periods_title, PAST_PERIODS_SHEET)
                        OpenRow(R.drawable.ic_directions, R.string.rest_label, DEFAULT_RECALC_BUDGET_CHOOSER)
                        OpenRow(R.drawable.ic_calendar, R.string.leftover_log_title, LEFTOVER_LOG_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.category_caps_title))) {
                        OpenRow(R.drawable.ic_money, R.string.category_caps_title, CATEGORY_CAPS_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.goals_title))) {
                        OpenRow(R.drawable.ic_balance_wallet, R.string.goals_title, GOALS_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.recurring_payments_title))) {
                        OpenRow(R.drawable.ic_autorenew, R.string.recurring_payments_title, RECURRING_PAYMENTS_SHEET)
                    }
                }

                Group(SettingsSection.ACCOUNTS) { showAll ->
                    if (showAll || visible(stringResource(R.string.multi_account_title), stringResource(R.string.accounts_title))) {
                        TextRow(
                            icon = painterResource(R.drawable.ic_currency),
                            text = stringResource(R.string.multi_account_title),
                            description = stringResource(R.string.multi_account_desc),
                            endContent = {
                                Switch(checked = multiAccountEnabled, onCheckedChange = null)
                            },
                            modifier = Modifier.toggleable(
                                value = multiAccountEnabled,
                                role = Role.Switch,
                                onValueChange = { spendsViewModel.setMultiAccountEnabled(it) },
                            ),
                        )
                    }
                    if (multiAccountEnabled && (showAll || visible(stringResource(R.string.accounts_title)))) {
                        OpenRow(R.drawable.ic_currency, R.string.accounts_title, ACCOUNTS_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.in_currency_label))) {
                        OpenRow(R.drawable.ic_currency, R.string.in_currency_label, CURRENCY_EDITOR)
                    }
                }

                Group(SettingsSection.CAPTURE) { showAll ->
                    if (showAll || visible(stringResource(R.string.capture_source_title))) {
                        CaptureSourceCard(
                            listenerEnabled = listenerEnabled,
                            autoCaptureEnabled = autoCaptureEnabled,
                            pendingCount = pendingCaptureCount,
                            onConnect = { openNotificationListenerSettings(context) },
                            onRecheck = { listenerEnabled = isNotificationListenerEnabled(context) },
                            onInspect = { appViewModel.openSheet(PathState(CAPTURE_LOG_SHEET)) },
                            onDisconnect = {
                                scope.launch { settingsRepo.switchNotificationAutoCaptureEnabled(false) }
                            },
                        )
                    }
                    if (showAll || visible(stringResource(R.string.notification_auto_capture_title))) {
                        NotificationAutoCaptureSetting(
                            onOpenLog = { appViewModel.openSheet(PathState(CAPTURE_LOG_SHEET)) },
                        )
                    }
                    if (showAll || visible(stringResource(R.string.pending_captures_title))) {
                        TextRow(icon = painterResource(R.drawable.ic_notifications), text = stringResource(R.string.pending_captures_title), endCaption = pendingCaptureCount.takeIf { it > 0 }?.toString(), modifier = Modifier.clickable { appViewModel.openSheet(com.danilkinkin.buckwheat.data.PathState(PENDING_CAPTURES_SHEET)) }, endIcon = painterResource(R.drawable.ic_arrow_right))
                    }
                    if (showAll || visible(stringResource(R.string.capture_retention_title))) {
                        CaptureRetentionSetting(
                            retentionDays = captureRetentionDays,
                            onRetentionChange = { days ->
                                scope.launch {
                                    settingsRepo.setCaptureRetentionDays(days)
                                    pendingCapturesViewModel.pruneByRetention(days)
                                }
                            },
                        )
                    }
                    if (showAll || visible(stringResource(R.string.notifications_title))) {
                        OpenRow(R.drawable.ic_notifications, R.string.notifications_title, NOTIFICATIONS_SHEET)
                    }
                }

                Group(SettingsSection.AI) { showAll ->
                    if (showAll || visible(stringResource(R.string.settings_ai_open), stringResource(R.string.local_ai_chat_title))) {
                        OpenRow(R.drawable.ic_comment, R.string.settings_ai_open, AGENT_CHAT_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.ai_intelligence_title))) {
                        AiIntelligenceSetting()
                    }
                    if (showAll || visible(stringResource(R.string.voice_ai_title))) {
                        OpenRow(R.drawable.ic_mic, R.string.voice_ai_title, VOICE_AI_SETTINGS_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.bubble_setting_title))) BubbleOverlaySetting()
                    if (showAll || visible(stringResource(R.string.ai_insight_title))) {
                        OpenRow(R.drawable.ic_analytics, R.string.ai_insight_title, AI_INSIGHT_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.local_ai_title))) {
                        OpenRow(R.drawable.ic_analytics, R.string.local_ai_title, LOCAL_AI_SETTINGS_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.patterns_title))) {
                        OpenRow(R.drawable.ic_equalizer, R.string.patterns_title, PATTERN_INSIGHTS_SHEET)
                    }
                }

                Group(SettingsSection.DATA) { showAll ->
                    if (showAll || visible(stringResource(R.string.import_csv))) {
                        TextRow(icon = painterResource(R.drawable.ic_file_download), text = stringResource(R.string.import_csv), modifier = Modifier.clickable { importCSV() }, endIcon = painterResource(R.drawable.ic_arrow_right))
                    }
                    if (showAll || visible(stringResource(R.string.screenshot_import_title))) {
                        OpenRow(R.drawable.ic_file_download, R.string.screenshot_import_title, SCREENSHOT_IMPORT_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.statement_import_title))) {
                        TextRow(icon = painterResource(R.drawable.ic_file_download), text = stringResource(R.string.statement_import_title), modifier = Modifier.clickable { importStatement() }, endIcon = painterResource(R.drawable.ic_arrow_right))
                    }
                    if (showAll || visible(stringResource(R.string.backup_data), stringResource(R.string.restore_backup))) {
                        BackupRestoreSetting(activityResultRegistryOwner = activityResultRegistryOwner)
                    }
                    if (showAll || visible(stringResource(R.string.tags_management_title))) {
                        OpenRow(R.drawable.ic_label, R.string.tags_management_title, TAGS_MANAGEMENT_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.categories_management_title))) {
                        OpenRow(R.drawable.ic_label, R.string.categories_management_title, CATEGORIES_MANAGEMENT_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.rules_title))) {
                        OpenRow(R.drawable.ic_autorenew, R.string.rules_title, RULES_MANAGEMENT_SHEET)
                    }
                }

                Group(SettingsSection.APPEARANCE) { showAll ->
                    if (showAll || visible(
                            stringResource(R.string.settings_section_appearance),
                            stringResource(R.string.appearance_summary),
                            stringResource(R.string.appearance_spacing),
                            stringResource(R.string.theme_label),
                            stringResource(R.string.appearance_accent),
                            stringResource(R.string.appearance_font),
                            stringResource(R.string.appearance_text_size),
                        )
                    ) ThemeSwitcher(appViewModel)
                    if (showAll || visible(stringResource(R.string.voice_widget_design_title))) VoiceWidgetDesignSetting(appViewModel = appViewModel)
                    if (showAll || visible(stringResource(R.string.category_widget_design_title))) CategoryWidgetDesignSetting(appViewModel = appViewModel)
                    if (showAll || visible(stringResource(R.string.home_widgets_label))) {
                        TryWidget(onTried = { onTriedWidget() })
                    }
                }

                Group(SettingsSection.PERMISSIONS) { showAll ->
                    if (showAll || visible(
                            stringResource(R.string.settings_section_permissions),
                            stringResource(R.string.permission_notifications_title),
                            stringResource(R.string.permission_microphone_title),
                            stringResource(R.string.permission_overlay_title),
                            stringResource(R.string.permission_notification_access_title),
                        )
                    ) PermissionsAccessSetting()
                }

                Group(SettingsSection.ABOUT) { showAll ->
                    if (showAll || visible(stringResource(R.string.version))) {
                        TextRow(text = stringResource(R.string.version, BuildConfig.VERSION_NAME))
                    }
                    if (showAll || visible(stringResource(R.string.about), stringResource(R.string.description))) {
                        About(Modifier.padding(start = 16.dp, end = 16.dp))
                    }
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
