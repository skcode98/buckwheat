package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.analytics.CurrentPeriodActions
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.ProfileSettings
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.data.AppLockViewModel
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.patterns.PATTERN_INSIGHTS_SHEET
import com.danilkinkin.buckwheat.mood.MoodTrackingSetting
import com.danilkinkin.buckwheat.prediction.SpendingPredictionSetting
import com.danilkinkin.buckwheat.screenshotimport.SCREENSHOT_IMPORT_SHEET
import com.danilkinkin.buckwheat.statementimport.rememberImportStatement
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.wallet.CURRENCY_EDITOR
import com.danilkinkin.buckwheat.wallet.WALLET_SHEET
import com.danilkinkin.buckwheat.wealth.WealthSetting
import com.danilkinkin.buckwheat.wallet.rememberImportCSV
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
    EXPERIMENTS("experiments", R.string.experiment_title, R.string.experiment_summary, R.drawable.ic_widgets),
    FEEDBACK("feedback", R.string.settings_section_feedback, R.string.settings_feedback_desc, R.drawable.ic_keyboard),
    BUDGET("budget", R.string.settings_section_budget, R.string.settings_budget_desc, R.drawable.ic_balance_wallet),
    REPORTS("reports", R.string.settings_reports, R.string.settings_reports_desc, R.drawable.ic_analytics),
    ACCOUNTS("accounts", R.string.settings_section_accounts, R.string.settings_accounts_desc, R.drawable.ic_currency),
    NOTIFICATIONS("notifications", R.string.notifications_title, R.string.settings_notifications_desc, R.drawable.ic_notifications),
    AI("ai", R.string.settings_section_ai, R.string.settings_ai_desc, R.drawable.ic_comment),
    DATA("data", R.string.settings_section_data, R.string.settings_data_desc, R.drawable.ic_file_download),
    APPEARANCE("appearance", R.string.settings_section_appearance, R.string.settings_appearance_desc, R.drawable.ic_dark_mode),
    WIDGETS("widgets", R.string.home_widgets_label, R.string.widget_gallery_desc, R.drawable.ic_widgets),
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
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    onTriedWidget: () -> Unit = {},
    activityResultRegistryOwner: androidx.activity.result.ActivityResultRegistryOwner? = null,
    section: SettingsSection? = null,
    sectionMissing: Boolean = false,
    onBack: () -> Unit = {},
) {
    val context = LocalContext.current
    val settingsRepo = remember { SettingsRepository(context) }
    val multiAccountEnabled by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()
    val profileFlow = remember { settingsRepo.getProfile() }
    val profile by profileFlow.collectAsStateWithLifecycle(initialValue = ProfileSettings())
    val profileStats = rememberProfileStats(spendsViewModel)
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
    var settingsQuery by rememberSaveable { mutableStateOf("") }
    val isSection = section != null || sectionMissing
    val searchQuery = if (!isSection) settingsQuery.trim() else ""
    val matchResults = mutableListOf<Boolean>()
    fun visible(vararg titles: String): Boolean {
        val matches = searchQuery.isBlank() || titles.any { it.contains(searchQuery, ignoreCase = true) }
        if (!isSection && settingsQuery.isNotBlank()) matchResults += matches
        return matches
    }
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

    // directOpen lets a group whose section page would hold a single row open its
    // destination sheet straight from the main page instead of a pointless hop.
    @Composable
    fun Group(group: SettingsSection, directOpen: String? = null, rows: @Composable (Boolean) -> Unit) {
        if (sectionMissing || (section != null && section != group)) return
        val label = stringResource(group.title)
        val showContent = section != null || settingsQuery.isNotBlank()
        SettingsGroup(
            title = label,
            summary = stringResource(group.summary),
            icon = group.icon,
            searching = showContent,
            onOpen = {
                if (directOpen != null) {
                    appViewModel.openSheet(PathState(directOpen))
                } else {
                    appViewModel.openSheet(
                        PathState(SETTINGS_SECTION_SHEET, mapOf("section" to group.key)),
                    )
                }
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
            if (!isSection) {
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
                        text = stringResource(
                            section?.title ?: R.string.settings_section_missing_title,
                        ),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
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
                if (!isSection) {
                    OutlinedTextField(
                        value = settingsQuery,
                        onValueChange = { settingsQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.gutter, vertical = spacing.gap),
                        shape = MaterialTheme.shapes.large,
                        label = { Text(stringResource(R.string.settings_search_hint)) },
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
                    if (visible(
                            stringResource(R.string.settings_profile_title),
                            stringResource(R.string.settings_profile_name),
                            stringResource(R.string.profile_stats_title),
                        )
                    ) {
                        ProfileSummary(profile) {
                            appViewModel.openSheet(
                                PathState(
                                    SETTINGS_PROFILE_SHEET,
                                    args = mapOf(
                                        "name" to profile.name,
                                        "bio" to profile.bio,
                                        "avatarId" to profile.avatarId,
                                        "color" to profile.backgroundColor,
                                    ),
                                ),
                            )
                        }
                        ProfileStatsPreview(
                            stats = profileStats,
                            currency = currency,
                            onClick = { appViewModel.openSheet(PathState(PROFILE_STATS_SHEET)) },
                        )
                    }

                    // Search history is a frequently used feature, so it stays at the
                    // top of the page instead of buried at the bottom of Preferences.
                    if (visible(stringResource(R.string.search_history_title))) {
                        Surface(
                            shape = featureCardShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.gutter),
                        ) {
                            ButtonRow(
                                icon = painterResource(R.drawable.ic_search),
                                text = stringResource(R.string.search_history_title),
                                endIcon = painterResource(R.drawable.ic_arrow_right),
                                onClick = {
                                    appViewModel.openSheet(PathState(SEARCH_HISTORY_SHEET))
                                },
                            )
                        }
                    }
                }

                Group(SettingsSection.PREFERENCES) { showAll ->
                    if (showAll || visible(stringResource(R.string.locale_label))) LangSwitcher()
                    if (showAll || visible(stringResource(R.string.settings_landing_screen_title))) LandingScreenSetting()
                    if (showAll || visible(stringResource(R.string.home_swipe_title))) HomeSwipeSetting()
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
                }

                Group(SettingsSection.EXPERIMENTS) { showAll ->
                    if (showAll || visible(
                            stringResource(R.string.dashboard_title),
                            stringResource(R.string.dashboard_description),
                            stringResource(R.string.tools_card_settings),
                            stringResource(R.string.dashboard_budget),
                            stringResource(R.string.dashboard_stats),
                            stringResource(R.string.dashboard_week),
                            stringResource(R.string.dashboard_categories),
                            stringResource(R.string.dashboard_trends),
                            stringResource(R.string.dashboard_recent),
                            stringResource(R.string.goals_title),
                            stringResource(R.string.dashboard_tools),
                            stringResource(R.string.tools_fullscreen_toggle),
                            stringResource(R.string.tools_pinned_goals),
                            stringResource(R.string.tools_pinned_accounts),
                            stringResource(R.string.tools_period_picker),
                        )
                    ) {
                        com.danilkinkin.buckwheat.home.DashboardSettings()
                    }
                    if (showAll || visible(stringResource(R.string.prediction_setting_title))) {
                        SpendingPredictionSetting()
                    }
                    if (showAll || visible(stringResource(R.string.mood_setting_title))) {
                        MoodTrackingSetting()
                    }
                    if (showAll || visible(
                            stringResource(R.string.wealth_setting_title),
                            stringResource(R.string.wealth_title),
                        )) {
                        WealthSetting()
                    }
                }

                Group(SettingsSection.FEEDBACK) { showAll ->
                    FeedbackSettings { title, description ->
                        showAll || visible(title, description)
                    }
                }

                Group(SettingsSection.BUDGET) { showAll ->
                    if (showAll || visible(stringResource(R.string.wallet_title))) {
                        OpenRow(R.drawable.ic_balance_wallet, R.string.wallet_title, WALLET_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.rest_label))) {
                        OpenRow(R.drawable.ic_directions, R.string.rest_label, DEFAULT_RECALC_BUDGET_CHOOSER)
                    }
                    if (showAll || visible(stringResource(R.string.leftover_log_title))) {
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

                Group(SettingsSection.REPORTS) { showAll ->
                    if (showAll || visible(stringResource(R.string.patterns_title))) {
                        OpenRow(R.drawable.ic_equalizer, R.string.patterns_title, PATTERN_INSIGHTS_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.past_periods_title))) {
                        OpenRow(R.drawable.ic_calendar, R.string.past_periods_title, PAST_PERIODS_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.ai_insight_title))) {
                        OpenRow(R.drawable.ic_analytics, R.string.ai_insight_title, AI_INSIGHT_SHEET)
                    }
                    if (showAll || visible(
                            stringResource(R.string.current_period_exports),
                            stringResource(R.string.report_pdf),
                            stringResource(R.string.report_print),
                            stringResource(R.string.report_month),
                            stringResource(R.string.export_to_csv),
                            stringResource(R.string.share_summary),
                        )
                    ) {
                        val categoriesViewModel: CategoriesManagementViewModel = hiltViewModel()
                        val allCategories by categoriesViewModel.allCategories.collectAsStateWithLifecycle()
                        val categoryEmojis = remember(allCategories) {
                            allCategories.associate { it.name to it.emoji }
                        }
                        CurrentPeriodActions(appViewModel, spendsViewModel, activityResultRegistryOwner, categoryEmojis)
                    }
                }

                Group(SettingsSection.ACCOUNTS) { showAll ->
                    if (showAll || visible(stringResource(R.string.multi_account_title))) {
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

                // The section page only ever held this one row, so the card opens
                // the notifications sheet directly from the main page.
                Group(SettingsSection.NOTIFICATIONS, directOpen = NOTIFICATIONS_SHEET) { showAll ->
                    if (showAll || visible(stringResource(R.string.notifications_title))) {
                        OpenRow(R.drawable.ic_notifications, R.string.notifications_title, NOTIFICATIONS_SHEET)
                    }
                }

                Group(SettingsSection.AI) { showAll ->
                    if (showAll || visible(stringResource(R.string.settings_ai_open))) {
                        OpenRow(R.drawable.ic_comment, R.string.settings_ai_open, AGENT_CHAT_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.ai_intelligence_title))) {
                        AiIntelligenceSetting()
                    }
                    if (showAll || visible(stringResource(R.string.ai_engine_title))) {
                        OpenRow(R.drawable.ic_mic, R.string.ai_engine_title, VOICE_AI_SETTINGS_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.local_ai_title))) {
                        OpenRow(R.drawable.ic_analytics, R.string.local_ai_title, LOCAL_AI_SETTINGS_SHEET)
                    }
                }

                Group(SettingsSection.DATA) { showAll ->
                    if (showAll || visible(stringResource(R.string.statement_files), stringResource(R.string.statement_import_title),
                            stringResource(R.string.statement_import_advanced_title), stringResource(R.string.statement_date_order))) {
                        ButtonRow(icon = painterResource(R.drawable.ic_file_download),
                            text = stringResource(R.string.statement_files),
                            endIcon = painterResource(R.drawable.ic_arrow_right), onClick = importStatement)
                        Text(stringResource(R.string.statement_mapping_hint), Modifier.padding(horizontal = 16.dp),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (showAll || visible(stringResource(R.string.screenshot_import_title))) {
                        OpenRow(R.drawable.ic_file_download, R.string.screenshot_import_title, SCREENSHOT_IMPORT_SHEET)
                    }
                    if (showAll || visible(stringResource(R.string.import_csv))) {
                        TextRow(icon = painterResource(R.drawable.ic_file_download), text = stringResource(R.string.import_csv), modifier = Modifier.clickable { importCSV() }, endIcon = painterResource(R.drawable.ic_arrow_right))
                    }
                    if (showAll || visible(
                            stringResource(R.string.backup_data),
                            stringResource(R.string.restore_backup),
                            stringResource(R.string.privacy_reveal),
                        )
                    ) {
                        if (com.danilkinkin.buckwheat.util.NumberDisplayConfig.maskAmounts) RevealAmounts()
                        else BackupRestoreSetting(activityResultRegistryOwner = activityResultRegistryOwner)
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

                Group(SettingsSection.APPEARANCE, directOpen = SETTINGS_CHANGE_THEME_SHEET) { showAll ->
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
                }

                Group(SettingsSection.WIDGETS) { showAll ->
                    if (showAll || visible(stringResource(R.string.home_widgets_label))) {
                        TryWidget(onTried = { onTriedWidget() })
                    }
                    if (showAll || visible(stringResource(R.string.voice_widget_design_title))) VoiceWidgetDesignSetting(appViewModel = appViewModel)
                    if (showAll || visible(stringResource(R.string.category_widget_design_title))) CategoryWidgetDesignSetting(appViewModel = appViewModel)
                }

                Group(SettingsSection.PERMISSIONS) { showAll ->
                    if (showAll || visible(
                            stringResource(R.string.settings_section_permissions),
                            stringResource(R.string.permission_notifications_title),
                            stringResource(R.string.permission_microphone_title),
                        )
                    ) PermissionsAccessSetting { title, description ->
                        showAll || visible(title, description)
                    }
                }

                Group(SettingsSection.ABOUT) { showAll ->
                    if (showAll || visible(stringResource(R.string.version))) {
                        TextRow(text = stringResource(R.string.version, BuildConfig.VERSION_NAME))
                    }
                    if (showAll || visible(stringResource(R.string.about), stringResource(R.string.description))) {
                        About(Modifier.padding(start = 16.dp, end = 16.dp))
                    }
                }

                if (sectionMissing) {
                    EmptyState(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.gutter, vertical = spacing.gap),
                        icon = painterResource(R.drawable.ic_info),
                        headline = stringResource(R.string.settings_section_missing_title),
                        description = stringResource(R.string.settings_section_missing_desc),
                    )
                }
                if (!sectionMissing && section == null && settingsQuery.isNotBlank() && matchResults.none { it }) {
                    EmptyState(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.gutter, vertical = spacing.gap),
                        icon = painterResource(R.drawable.ic_search),
                        description = stringResource(R.string.settings_empty_search),
                    )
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
