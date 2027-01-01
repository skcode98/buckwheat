package com.danilkinkin.buckwheat.home

import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.base.BottomSheetWrapper
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.ProfileSettings
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.di.TUTORS
import com.danilkinkin.buckwheat.editor.category.CATEGORY_SELECTOR_SHEET
import com.danilkinkin.buckwheat.editor.category.CategorySelectorSheet
import com.danilkinkin.buckwheat.editor.toolbar.DEBUG_MENU_SHEET
import com.danilkinkin.buckwheat.editor.toolbar.DebugMenu
import com.danilkinkin.buckwheat.editor.toolbar.restBudgetPill.BUDGET_IS_OVER_DESCRIPTION_SHEET
import com.danilkinkin.buckwheat.editor.toolbar.restBudgetPill.BudgetIsOverDescription
import com.danilkinkin.buckwheat.editor.toolbar.restBudgetPill.NEW_DAY_BUDGET_DESCRIPTION_SHEET
import com.danilkinkin.buckwheat.editor.toolbar.restBudgetPill.NewDayBudgetDescription
import com.danilkinkin.buckwheat.effects.Confetti
import com.danilkinkin.buckwheat.analytics.ANALYTICS_SHEET
import com.danilkinkin.buckwheat.analytics.Analytics
import com.danilkinkin.buckwheat.analytics.CATEGORY_HISTORY_SHEET
import com.danilkinkin.buckwheat.analytics.VIEWER_HISTORY_SHEET
import com.danilkinkin.buckwheat.analytics.ViewerHistory
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.onboarding.ON_BOARDING_SHEET
import com.danilkinkin.buckwheat.onboarding.Onboarding
import com.danilkinkin.buckwheat.patterns.PATTERN_INSIGHTS_SHEET
import com.danilkinkin.buckwheat.patterns.PatternsSheet
import com.danilkinkin.buckwheat.recalcBudget.RECALCULATE_DAILY_BUDGET_SHEET
import com.danilkinkin.buckwheat.recalcBudget.RecalcBudget
import com.danilkinkin.buckwheat.settings.*
import com.danilkinkin.buckwheat.agent.settings.AGENT_CHART_SHEET
import com.danilkinkin.buckwheat.agent.settings.AGENT_CHAT_SHEET
import com.danilkinkin.buckwheat.agent.settings.LOCAL_AI_SETTINGS_SHEET
import com.danilkinkin.buckwheat.agent.settings.AgentChatSheet
import com.danilkinkin.buckwheat.agent.settings.LocalAiChartSheet
import com.danilkinkin.buckwheat.agent.settings.LocalAiSettingsSheet
import com.danilkinkin.buckwheat.screenshotimport.SCREENSHOT_IMPORT_SHEET
import com.danilkinkin.buckwheat.screenshotimport.ScreenshotImportSheet
import com.danilkinkin.buckwheat.statementimport.STATEMENT_IMPORT_SHEET
import com.danilkinkin.buckwheat.statementimport.StatementImportSheet
import com.danilkinkin.buckwheat.billbreakdown.ui.BILL_BREAKDOWN_SHEET
import com.danilkinkin.buckwheat.billbreakdown.ui.BILL_ITEM_SEARCH_SHEET
import com.danilkinkin.buckwheat.billbreakdown.ui.BillAnalyticsSheet
import com.danilkinkin.buckwheat.billbreakdown.ui.BILL_ANALYTICS_SHEET
import com.danilkinkin.buckwheat.billbreakdown.ui.BillBreakdownSheet
import com.danilkinkin.buckwheat.billbreakdown.ui.BillItemSearchSheet
import com.danilkinkin.buckwheat.prediction.SPENDING_PREDICTION_SHEET
import com.danilkinkin.buckwheat.prediction.SpendingPredictionSheet
import com.danilkinkin.buckwheat.mood.MOOD_ANALYTICS_SHEET
import com.danilkinkin.buckwheat.mood.MoodAnalyticsSheet
import com.danilkinkin.buckwheat.wallet.*
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.util.*

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun BottomSheets(
    activityResultRegistryOwner: ActivityResultRegistryOwner?,
    appViewModel: AppViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
) {
    val isDebug = appViewModel.isDebug.collectAsStateWithLifecycle()
    val coroutineScope = rememberCoroutineScope()

    val requireSetBudget by spendsViewModel.requireSetBudget.collectAsStateWithLifecycle()
    val requireReapplyBudget by spendsViewModel.requireReapplyBudget.collectAsStateWithLifecycle()
    val periodFinished by spendsViewModel.periodFinished.collectAsStateWithLifecycle()

    // Wrapper order below is not navigation-significant. Every sheet is a sibling
    // of the same Box, and BottomSheetWrapper derives its z-order and its Back
    // priority from the open sheet stack (AppViewModel.sheetStates), so a sheet
    // opened from another one always renders above it.
    BottomSheetWrapper(
        name = WALLET_SHEET,
        requiresAmounts = true,
        cancelable = !requireSetBudget && !periodFinished,
    ) { state ->
        Wallet(
            forceChange = periodFinished || requireSetBudget || requireReapplyBudget,
            activityResultRegistryOwner = activityResultRegistryOwner,
            onClose = {
                spendsViewModel.cancelReapplyBudget()
                coroutineScope.launch {
                    state.hide()
                }
            }
        )
    }

    BottomSheetWrapper(
        name = FORECAST_SHEET,
        requiresAmounts = true,
    ) { state ->
        ForecastSheet(spendsViewModel, onBack = { coroutineScope.launch { state.hide() } })
    }

    BottomSheetWrapper(
        name = BUDGET_SUGGESTION_SHEET,
        requiresAmounts = true,
    ) { state ->
        BudgetSuggestionSheet(
            model = spendsViewModel,
            mode = state.args[BUDGET_SUGGESTION_MODE] as? String ?: BUDGET_SUGGESTION_MODE_SUGGESTED,
            onBack = { coroutineScope.launch { state.hide() } },
            onApply = { result -> coroutineScope.launch { state.hide(result) } },
        )
    }

    BottomSheetWrapper(
        name = SPENDING_PREDICTION_SHEET,
        requiresAmounts = true,
    ) { state ->
        SpendingPredictionSheet(
            model = spendsViewModel,
            onBack = { coroutineScope.launch { state.hide() } },
        )
    }

    BottomSheetWrapper(
        name = MOOD_ANALYTICS_SHEET,
        requiresAmounts = true,
    ) { state ->
        MoodAnalyticsSheet(
            onBack = { coroutineScope.launch { state.hide() } },
        )
    }

    BottomSheetWrapper(
        name = CURRENCY_EDITOR,
    ) { state ->
        CurrencyEditor(
            onClose = {
                coroutineScope.launch {
                    state.hide()
                }
            }
        )
    }

    BottomSheetWrapper(
        name = FINISH_DATE_SELECTOR_SHEET,
    ) { state ->
        FinishDateSelector(
            selectDate = state.args["initialDate"] as? Date?,
            selectStartDate = state.args["initialStartDate"] as? Date?,
            disableBeforeDate = state.args["disableBeforeDate"] as? Date?,
            disableAfterDate = state.args["disableAfterDate"] as? Date?,
            onBackPressed = {
                coroutineScope.launch {
                    state.hide()
                }
            },
            onApply = { startDate, finishDate ->
                coroutineScope.launch {
                    state.hide(mapOf("startDate" to startDate, "finishDate" to finishDate))
                }
            },
        )
    }

    BottomSheetWrapper(
        name = SETTINGS_SHEET,
    ) { state ->
        Settings(
            onTriedWidget = {
                coroutineScope.launch { state.callback(emptyMap()) }
            },
            activityResultRegistryOwner = activityResultRegistryOwner,
        )
    }

    // Second level of the Settings menu: each group opens here with a back
    // arrow, and the sheet stack keeps Back closing only this page.
    BottomSheetWrapper(
        name = SETTINGS_SECTION_SHEET,
    ) { state ->
        val section = SettingsSection.fromKey(state.args["section"] as? String)
        Settings(
            section = section,
            sectionMissing = section == null,
            onBack = {
                coroutineScope.launch { state.hide() }
            },
            activityResultRegistryOwner = activityResultRegistryOwner,
        )
    }

    BottomSheetWrapper(
        name = CARDS_SETTINGS_SHEET,
    ) {
        CardsSettingsSheet()
    }

    // Composed after SETTINGS_SHEET on purpose: ModalBottomSheetLayout is an inline
    // layout, so later siblings draw above earlier ones. Opening the Rest chooser from
    // inside Settings must stack it over the settings sheet, not behind it.
    BottomSheetWrapper(
        name = DEFAULT_RECALC_BUDGET_CHOOSER,
    ) { state ->
        DefaultRecalcBudgetChooser(
            onClose = {
                coroutineScope.launch {
                    state.hide()
                }
            }
        )
    }

    BottomSheetWrapper(
        name = VOICE_AI_SETTINGS_SHEET,
    ) {
        VoiceAiSettingsSheet()
    }

    BottomSheetWrapper(
        name = AI_INSIGHT_SHEET,
    ) {
        AiInsightSheet()
    }

    BottomSheetWrapper(
        name = LOCAL_AI_SETTINGS_SHEET,
    ) {
        LocalAiSettingsSheet()
    }

    BottomSheetWrapper(
        name = AGENT_CHAT_SHEET,
        requiresAmounts = true,
    ) {
        AgentChatSheet()
    }

    BottomSheetWrapper(
        name = AGENT_CHART_SHEET,
        requiresAmounts = true,
    ) { state ->
        LocalAiChartSheet(
            specJson = state.args["specJson"] as? String,
        )
    }

    BottomSheetWrapper(
        name = PATTERN_INSIGHTS_SHEET,
    ) {
        PatternsSheet()
    }

    BottomSheetWrapper(
        name = NOTIFICATIONS_SHEET,
    ) {
        val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
        NotificationsSheet(currency ?: ExtendCurrency.none())
    }

    BottomSheetWrapper(
        name = RECALCULATE_DAILY_BUDGET_SHEET,
        requiresAmounts = true,
        cancelable = false,
    ) { state ->
        RecalcBudget(
            onClose = {
                coroutineScope.launch { state.hide() }
            }
        )
    }

    BottomSheetWrapper(
        name = ANALYTICS_SHEET,
        cancelable = !periodFinished,
    ) { state ->
        Analytics(
            activityResultRegistryOwner = activityResultRegistryOwner,
            onCreateNewPeriod = {
                appViewModel.openSheet(PathState(WALLET_SHEET))
            },
            onClose = {
                coroutineScope.launch { state.hide() }
            },
        )
    }

    BottomSheetWrapper(name = VIEWER_HISTORY_SHEET) { state ->
        ViewerHistory(
            onlyDay = state.args["onlyDay"] as? LocalDate?,
            budgetOnly = state.args["budgetOnly"] == true,
            onClose = {
                coroutineScope.launch { state.hide() }
            }
        )
    }

    BottomSheetWrapper(name = CATEGORY_HISTORY_SHEET) { state ->
        ViewerHistory(
            onlyCategoryKey = state.args["onlyCategoryKey"] as? CategoryKey?,
            budgetOnly = state.args["budgetOnly"] == true,
            showAllPeriods = state.args["showAllPeriods"] as? Boolean ?: false,
            onClose = {
                coroutineScope.launch { state.hide() }
            }
        )
    }

    BottomSheetWrapper(
        name = ON_BOARDING_SHEET,
        cancelable = false,
    ) { state ->
        Onboarding(
            onSetBudget = {
                appViewModel.openSheet(PathState(WALLET_SHEET))
                appViewModel.activateTutorial(TUTORS.SWIPE_EDIT_SPENT)
            },
            onClose = {
                coroutineScope.launch { state.hide() }
            },
        )
    }

    BottomSheetWrapper(
        name = NEW_DAY_BUDGET_DESCRIPTION_SHEET,
    ) { state ->
        NewDayBudgetDescription(
            onClose = {
                coroutineScope.launch { state.hide() }
            },
        )
    }

    BottomSheetWrapper(
        name = BUDGET_IS_OVER_DESCRIPTION_SHEET,
    ) { state ->
        BudgetIsOverDescription(
            onClose = {
                coroutineScope.launch { state.hide() }
            },
        )
    }

    if (isDebug.value) {
        BottomSheetWrapper(
            name = DEBUG_MENU_SHEET,
        ) { state ->
            DebugMenu(
                onClose = {
                    coroutineScope.launch { state.hide() }
                },
            )
        }
    }

    BottomSheetWrapper(
        name = SETTINGS_CHANGE_THEME_SHEET,
    ) { state ->
        ThemeSwitcherDialog(
            onClose = {
                coroutineScope.launch { state.hide() }
            }
        )
    }

    BottomSheetWrapper(
        name = SETTINGS_PROFILE_SHEET,
    ) { state ->
        ProfileEditorSheet(
            initial = ProfileSettings(
                name = state.args["name"] as? String ?: "",
                bio = state.args["bio"] as? String ?: "",
                avatarId = state.args["avatarId"] as? Int ?: 0,
                backgroundColor = state.args["color"] as? Int ?: 0,
            ),
            onClose = {
                coroutineScope.launch { state.hide() }
            },
        )
    }

    BottomSheetWrapper(
        name = PROFILE_STATS_SHEET,
        requiresAmounts = true,
    ) { state ->
        ProfileStatsSheet(
            model = spendsViewModel,
            onBack = { coroutineScope.launch { state.hide() } },
        )
    }

    BottomSheetWrapper(
        name = SETTINGS_CHANGE_LOCALE_SHEET,
    ) { state ->
        LangSwitcherDialog(
            onClose = {
                coroutineScope.launch { state.hide() }
            }
        )
    }

    BottomSheetWrapper(
        name = LANDING_SCREEN_SHEET,
    ) { state ->
        LandingScreenChooserSheet(
            onClose = {
                coroutineScope.launch { state.hide() }
            },
        )
    }

    BottomSheetWrapper(
        name = HOME_SWIPE_SHEET,
    ) { state ->
        HomeSwipeChooserSheet(
            onClose = {
                coroutineScope.launch { state.hide() }
            },
        )
    }

    BottomSheetWrapper(
        name = BACKUP_PRIVACY_MODE_SHEET,
    ) { state ->
        BackupPrivacyModeChooserSheet(
            onClose = {
                coroutineScope.launch { state.hide() }
            },
        )
    }

    BottomSheetWrapper(
        name = SETTINGS_TRY_WIDGET_SHEET,
    ) { state ->
        TryWidgetDialog()
    }

    BottomSheetWrapper(
        name = SETTINGS_CHANGE_WIDGET_DESIGN_SHEET,
    ) { state ->
        VoiceWidgetDesignSettingDialog(
            onClose = {
                coroutineScope.launch { state.hide() }
            }
        )
    }

    BottomSheetWrapper(
        name = SETTINGS_CHANGE_CATEGORY_WIDGET_DESIGN_SHEET,
    ) { state ->
        CategoryWidgetDesignSettingDialog(
            onClose = {
                coroutineScope.launch { state.hide() }
            }
        )
    }

    BottomSheetWrapper(
        name = TAGS_MANAGEMENT_SHEET,
    ) { state ->
        TagsManagementSheet()
    }

    BottomSheetWrapper(
        name = CATEGORIES_MANAGEMENT_SHEET,
    ) { state ->
        CategoriesManagementSheet()
    }

    BottomSheetWrapper(
        name = NORMALIZATION_SHEET,
    ) { state ->
        NormalizationSheet()
    }

    BottomSheetWrapper(
        name = CATEGORY_CAPS_SHEET,
        requiresAmounts = true,
    ) { state ->
        CategoryCapsSheet()
    }

    BottomSheetWrapper(
        name = RULES_MANAGEMENT_SHEET,
        requiresAmounts = true,
    ) {
        RulesManagementSheet()
    }

    BottomSheetWrapper(
        name = CATEGORY_SELECTOR_SHEET,
    ) { state ->
        CategorySelectorSheet(
            onClose = {
                coroutineScope.launch {
                    state.hide()
                }
            },
        )
    }

    BottomSheetWrapper(
        name = PAST_PERIODS_SHEET,
    ) { state ->
        PastPeriodsSheet()
    }

    BottomSheetWrapper(
        name = RECURRING_PAYMENTS_SHEET,
        requiresAmounts = true,
    ) { state ->
        RecurringPaymentsSheet(
            suggestedAmount = (state.args["suggestedAmount"] as? BigDecimal),
            suggestedComment = state.args["suggestedComment"] as? String,
            suggestedDay = (state.args["suggestedDay"] as? Int),
        )
    }

    BottomSheetWrapper(
        name = RECURRING_CHARGE_CONFIRM_SHEET,
        requiresAmounts = true,
        cancelable = false,
    ) { state ->
        RecurringChargeConfirmSheet(
            onClose = {
                coroutineScope.launch { state.hide() }
            }
        )
    }

    BottomSheetWrapper(
        name = GOALS_SHEET,
        requiresAmounts = true,
    ) {
        val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
        GoalsSheet(currency = currency ?: ExtendCurrency.none())
    }

    BottomSheetWrapper(
        name = PERIOD_DETAIL_SHEET,
        requiresAmounts = true,
    ) { state ->
        PeriodDetailSheet()
    }

    BottomSheetWrapper(
        name = SEARCH_HISTORY_SHEET,
    ) { state ->
        SearchHistorySheet()
    }

    BottomSheetWrapper(
        name = MONEY_FORMAT_SHEET,
    ) {
        val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
        MoneyFormatSheet(currency ?: ExtendCurrency.none())
    }

    BottomSheetWrapper(
        name = SCREENSHOT_IMPORT_SHEET,
        requiresAmounts = true,
    ) {
        ScreenshotImportSheet()
    }

    BottomSheetWrapper(
        name = STATEMENT_IMPORT_SHEET,
        requiresAmounts = true,
    ) {
        StatementImportSheet()
    }

    BottomSheetWrapper(
        name = ACCOUNTS_SHEET,
    ) { state ->
        AccountsSheet(initialEditId = state.args["editAccountId"] as? Long)
    }

    BottomSheetWrapper(
        name = ACCOUNT_DETAIL_SHEET,
    ) { state ->
        val scope = rememberCoroutineScope()
        val appViewModel: AppViewModel = hiltViewModel()
        AccountDetailSheet(
            initialMonth = state.args["month"] as? String,
            initialBalances = state.args["balances"] == true,
            initialRoute = state.args["route"] as? String,
            accountId = state.args["accountId"] as? Long,
            onClose = { scope.launch { state.hide() } },
            onEdit = { account ->
                scope.launch {
                    state.hide()
                    appViewModel.openSheet(
                        PathState(ACCOUNTS_SHEET, mapOf("editAccountId" to account.id)),
                    )
                }
            },
        )
    }

    BottomSheetWrapper(
        name = BILL_BREAKDOWN_SHEET,
        requiresAmounts = true,
    ) { state ->
        val scope = rememberCoroutineScope()
        BillBreakdownSheet(
            transactionUid = state.args["transactionUid"] as? Int,
            pendingMode = state.args["pendingMode"] as? Boolean ?: false,
            onClose = { scope.launch { state.hide() } },
        )
    }

    BottomSheetWrapper(
        name = BILL_ITEM_SEARCH_SHEET,
    ) { state ->
        val scope = rememberCoroutineScope()
        val appViewModel: AppViewModel = hiltViewModel()
        BillItemSearchSheet(
            initialQuery = state.args["initialQuery"] as? String,
            initialMerchant = state.args["merchant"] as? String,
            initialCategory = state.args["category"] as? String,
            onClose = { scope.launch { state.hide() } },
            onOpenAnalytics = { appViewModel.openSheet(PathState(BILL_ANALYTICS_SHEET)) },
        )
    }

    BottomSheetWrapper(
        name = BILL_ANALYTICS_SHEET,
    ) { state ->
        val scope = rememberCoroutineScope()
        BillAnalyticsSheet(
            onClose = { scope.launch { state.hide() } },
        )
    }

    BottomSheetWrapper(
        name = LEFTOVER_LOG_SHEET,
    ) { state ->
        val scope = rememberCoroutineScope()
        LeftoverLogSheet(
            onClose = { scope.launch { state.hide() } },
        )
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // Keep celebration particles above the sheet stack.
            .zIndex(Float.MAX_VALUE)
    ) {
        Confetti(
            modifier = Modifier.fillMaxSize(),
            controller = appViewModel.confettiController,
        )
    }
}
