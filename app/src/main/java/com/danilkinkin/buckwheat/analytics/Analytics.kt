package com.danilkinkin.buckwheat.analytics

import com.danilkinkin.buckwheat.ui.PrimaryAction
import android.util.Log
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.Switch
import com.danilkinkin.buckwheat.settings.AccountsViewModel
import com.danilkinkin.buckwheat.settings.MonthPicker
import com.danilkinkin.buckwheat.settings.SettingsSection
import com.danilkinkin.buckwheat.settings.SETTINGS_SECTION_SHEET
import com.danilkinkin.buckwheat.settings.monthLabel
import com.danilkinkin.buckwheat.settings.monthOptions
import com.danilkinkin.buckwheat.settings.monthStart
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import com.danilkinkin.buckwheat.util.numberFormat
import java.time.YearMonth
import java.time.LocalDate
import com.danilkinkin.buckwheat.util.toLocalDate
import com.danilkinkin.buckwheat.util.toDate
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.accounts.AccountActivity
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.analytics.categoriesChart.CategoriesChartCard
import com.danilkinkin.buckwheat.analytics.categoriesChart.SpendCategoriesCard
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.budget.BudgetLevel
import com.danilkinkin.buckwheat.data.budget.budgetLevel
import com.danilkinkin.buckwheat.data.budget.isBudgetPaused
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.categories.SpendCategoriesViewModel
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.errorForReport
import com.danilkinkin.buckwheat.mood.MOOD_ANALYTICS_SHEET
import com.danilkinkin.buckwheat.mood.MoodWidgetCard
import com.danilkinkin.buckwheat.mood.rememberMoodTrackingEnabled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.danilkinkin.buckwheat.settings.ANALYTICS_CARD_DEFAULT_ORDER
import com.danilkinkin.buckwheat.settings.AnalyticsCard
import com.danilkinkin.buckwheat.settings.CardLayout
import com.danilkinkin.buckwheat.settings.CategoriesManagementViewModel
import com.danilkinkin.buckwheat.settings.CategoryCapsViewModel
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.util.countDays
import com.danilkinkin.buckwheat.analytics.insights.InsightsSection
import com.danilkinkin.buckwheat.analytics.insights.buildInsightInputs
import com.danilkinkin.buckwheat.analytics.insights.runwayInput
import com.danilkinkin.buckwheat.analytics.insights.upcomingBills
import com.danilkinkin.buckwheat.analytics.report.PdfReportWriter
import com.danilkinkin.buckwheat.analytics.report.ReportCategory
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.categoryTotals
import com.danilkinkin.buckwheat.analytics.report.ReportLabels
import com.danilkinkin.buckwheat.analytics.report.periodReport
import com.danilkinkin.buckwheat.analytics.report.currentReportRows
import com.danilkinkin.buckwheat.wallet.DaysLeftCard
import com.danilkinkin.buckwheat.wallet.WALLET_SHEET
import com.danilkinkin.buckwheat.wallet.rememberExportCSV
import java.math.BigDecimal
import java.util.*

const val ANALYTICS_SHEET = "finishPeriod"

data class Size(val width: Dp, val height: Dp)

@Composable
fun Analytics(
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    appViewModel: AppViewModel = hiltViewModel(),
    activityResultRegistryOwner: ActivityResultRegistryOwner? = null,
    onCreateNewPeriod: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    val periodFinished by spendsViewModel.periodFinished.collectAsStateWithLifecycle()
    val periodRows by spendsViewModel.periodTransactions.collectAsStateWithLifecycle()
    // Scoped to the plan's accounts for every budget metric/chart; history keeps all rows.
    val spends by spendsViewModel.periodBudgetSpends.collectAsStateWithLifecycle()
    val moodTrackingEnabled = rememberMoodTrackingEnabled()
    val wholeBudget by spendsViewModel.budget.collectAsStateWithLifecycle()
    val dailyBudget by spendsViewModel.dailyBudget.collectAsStateWithLifecycle()
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
    val startPeriodDate by spendsViewModel.startPeriodDate.collectAsStateWithLifecycle()
    val finishPeriodDate by spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()
    val periods by spendsViewModel.budgetPeriods.collectAsStateWithLifecycle()
    val archive by spendsViewModel.archivedTransactions.collectAsStateWithLifecycle()
    val recurringTemplates by spendsViewModel.recurringTemplates.collectAsStateWithLifecycle()
    val balances by spendsViewModel.accountBalances.collectAsStateWithLifecycle()
    val accounts by spendsViewModel.accounts.collectAsStateWithLifecycle()
    val scope by spendsViewModel.budgetScope.collectAsStateWithLifecycle()
    val ids = remember(scope) { parseAccountIds(scope.accountIds) }
    val defaultId = AccountBalances.defaultAccountId(accounts)
    val transactions = remember(periodRows, ids, defaultId) { analyticsRows(periodRows, ids, defaultId) }
    val budgetPeriods = remember(periods, scope, currency, startPeriodDate) {
        comparablePeriods(periods, scope, currency.value.orEmpty()).filter {
            effectiveFinishDate(it).toLocalDate() <= startPeriodDate.toLocalDate()
        }
    }
    val archivedTransactions = remember(archive, budgetPeriods, ids, defaultId) {
        val eligible = budgetPeriods.map { it.id }.toSet()
        archive.filter { it.periodId in eligible && isAccountInBudgetScope(it.accountId, ids, defaultId) }
    }
    val accountBalances = remember(balances, accounts, currency, ids) {
        val display = AccountBalances.resolveCurrencyCode("", currency.value.orEmpty())
        val included = accounts.filter {
            (ids.isEmpty() || it.id in ids) &&
                AccountBalances.resolveCurrencyCode(it.currencyCode, currency.value.orEmpty()) == display
        }.map { it.id }.toSet()
        balances.filterKeys { it in included }
    }
    val scrollState = rememberScrollState()
    val reportContext = LocalContext.current

    // Analytics card layout (Settings > Preferences > Home & analytics cards). Defaults
    // keep today's set and order, so the column is unchanged until the user edits it.
    val settingsRepository = remember { SettingsRepository(reportContext) }
    val analyticsCards by remember { settingsRepository.getAnalyticsCardsLayout() }
        .collectAsStateWithLifecycle(initialValue = CardLayout.defaultLayout(ANALYTICS_CARD_DEFAULT_ORDER))

    // Same selection inputs as SpendsTrendCard's internal lookup (start, finish, type), so
    // both cards always compare against the same previous period.
    val previousPeriod = remember(budgetPeriods, startPeriodDate, finishPeriodDate) {
        findPreviousPeriod(budgetPeriods, startPeriodDate, finishPeriodDate)
    }
    val finishPeriodActualDate by spendsViewModel.finishPeriodActualDate.collectAsStateWithLifecycle()
    val elapsedEnd = listOfNotNull(Date(), finishPeriodDate, finishPeriodActualDate).min()
    val elapsedDays = countDays(elapsedEnd, startPeriodDate).coerceAtLeast(1)
    val currentSpent = remember(spends) {
        spends.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
    }
    val budgetCurrency by spendsViewModel.budgetCurrency.collectAsStateWithLifecycle()
    val budgetPaused = isBudgetPaused(budgetCurrency, currency.value)
    val budgetLevelNow = if (wholeBudget > BigDecimal.ZERO) {
        budgetLevel(currentSpent, wholeBudget)
    } else {
        BudgetLevel.OK
    }
    // Real income only removed with the hero summary; the synthetic budget-marker
    // rows were never money received.

    val spendCategoriesViewModel: SpendCategoriesViewModel = hiltViewModel()
    val isCategorizing by spendCategoriesViewModel.isCategorizing.collectAsStateWithLifecycle()

    val categoriesViewModel: CategoriesManagementViewModel = hiltViewModel()
    val allCategories by categoriesViewModel.allCategories.collectAsStateWithLifecycle()
    val categoryEmojis = remember(allCategories) {
        allCategories.associate { it.name to it.emoji }
    }

    val categoryCapsViewModel: CategoryCapsViewModel = hiltViewModel()
    val categoryCaps by categoryCapsViewModel.caps.collectAsStateWithLifecycle()

    LaunchedEffect(spends) {
        spendCategoriesViewModel.categorizeUncategorized()
    }

    // Need to hide calendar after migration to transactions,
    // because after migration can't restore some transactions like INCOME & SET_DAILY_BUDGET
    val afterMigrationToTransactions =
        remember(transactions) { mutableStateOf(transactions.none { it.type == TransactionType.INCOME }) }




    val spacing = LocalAppearance.current.spacing
    val navigationBarHeight =
        LocalWindowInsets.current.calculateBottomPadding().coerceAtLeast(16.dp)

    Surface(Modifier.fillMaxSize()) {
        Column {
            if (!periodFinished) {
                MiddlePeriodAnalyticsHeader(
                    onClose = onClose,
                )
            }
            Column(
                modifier = Modifier.verticalScroll(scrollState)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = spacing.gutter),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (periodFinished) {
                        FinishedPeriodHeader(
                            scrollState = scrollState,
                            hasSpends = spends.isNotEmpty(),
                        )
                    }
                    Column(Modifier.fillMaxWidth()) {
                        val configuration = androidx.compose.ui.platform.LocalConfiguration.current
                        val stackCards = configuration.screenWidthDp < 360 * configuration.fontScale
                        // Cards render in the user's saved order (Settings > Preferences >
                        // Home & analytics cards). Each slot keeps its original trailing
                        // spacing, and its own data conditions still gate it.
                        analyticsCards.visibleInOrder().forEach { card ->
                            when (card) {
                                AnalyticsCard.BUDGET_PAUSED -> if (budgetPaused) {
                                    BudgetPausedBanner(
                                        budgetCurrency = budgetCurrency,
                                        currentCurrency = currency.value.orEmpty(),
                                        onReapply = {
                                            spendsViewModel.reapplyBudget()
                                            appViewModel.openSheet(PathState(WALLET_SHEET))
                                        },
                                    )
                                    Spacer(modifier = Modifier.height(spacing.gutter))
                                }

                                AnalyticsCard.WHOLE_BUDGET -> {
                                    WholeBudgetCard(
                                        budget = wholeBudget,
                                        currency = currency,
                                        startDate = startPeriodDate,
                                        finishDate = finishPeriodDate,
                                        actualFinishDate = finishPeriodActualDate,
                                        level = budgetLevelNow,
                                        paused = budgetPaused,
                                    )
                                    Spacer(modifier = Modifier.height(spacing.gutter))
                                }

                                AnalyticsCard.FINANCIAL_HEALTH -> {
                                    com.danilkinkin.buckwheat.analytics.health.FinancialHealthCard(
                                        transactions = transactions,
                                        archivedTransactions = archivedTransactions,
                                        startDate = startPeriodDate,
                                        finishDate = finishPeriodActualDate ?: finishPeriodDate ?: Date(),
                                        accounts = accounts,
                                        balances = accountBalances,
                                    )
                                    Spacer(modifier = Modifier.height(spacing.gutter))
                                }

                                AnalyticsCard.REST_AND_DAYS -> if (spends.isNotEmpty()) {
                                    if (stackCards) {
                                        RestAndSpentBudgetCard(modifier = Modifier.fillMaxWidth(), bigVariant = true)
                                        if (!periodFinished && finishPeriodDate != null) {
                                            Box(Modifier.fillMaxWidth().padding(top = spacing.gutter).height(120.dp),
                                                contentAlignment = androidx.compose.ui.Alignment.Center) {
                                                DaysLeftCard(startDate = startPeriodDate, finishDate = finishPeriodDate)
                                            }
                                        }
                                    } else Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(IntrinsicSize.Min),
                                    ) {
                                        RestAndSpentBudgetCard(modifier = Modifier.weight(1f))
                                        Spacer(modifier = Modifier.width(spacing.gutter))
                                        if (periodFinished) {
                                            FillCircleStub()
                                        } else {
                                            DaysLeftCard(
                                                startDate = startPeriodDate,
                                                finishDate = finishPeriodDate,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(spacing.gutter))
                                }

                                AnalyticsCard.MIN_MAX_SPENT -> if (spends.isNotEmpty()) {
                                    if (stackCards) {
                                        Column(verticalArrangement = Arrangement.spacedBy(spacing.gutter)) {
                                            for (minimum in listOf(true, false)) {
                                                MinMaxSpentCard(Modifier.fillMaxWidth(), isMin = minimum,
                                                    spends = spends, currency = currency)
                                            }
                                        }
                                    } else Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(IntrinsicSize.Min),
                                    ) {
                                        MinMaxSpentCard(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight(),
                                            isMin = true,
                                            spends = spends,
                                            currency = currency,
                                        )
                                        Spacer(modifier = Modifier.width(spacing.gutter))
                                        MinMaxSpentCard(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight(),
                                            isMin = false,
                                            spends = spends,
                                            currency = currency,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(spacing.gutter))
                                }

                                AnalyticsCard.SPENDS_COUNT -> if (spends.isNotEmpty()) {
                                    SpendsCountCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        count = spends.size,
                                        period = stringResource(
                                            R.string.period_range,
                                            java.text.DateFormat.getDateInstance().format(startPeriodDate),
                                            java.text.DateFormat.getDateInstance().format(finishPeriodActualDate ?: finishPeriodDate ?: Date()),
                                        ),
                                        spent = numberFormat(reportContext, remember(spends) { spends.sumOf { it.value } }, currency),
                                    )
                                    Spacer(modifier = Modifier.height(spacing.gutter + 20.dp))
                                }

                                AnalyticsCard.SPENDS_CALENDAR -> if (spends.isNotEmpty() && !afterMigrationToTransactions.value) {
                                    val finishDate = finishPeriodDate
                                    if (finishDate != null) {
                                        SpendsCalendar(
                                            modifier = Modifier.zIndex(-1f),
                                            budget = wholeBudget,
                                            transactions = transactions,
                                            startDate = startPeriodDate,
                                            finishDate = finishDate,
                                            actualFinishDate = finishPeriodActualDate,
                                            currency = currency,
                                            dailyBudget = dailyBudget,
                                            onDayClick = { date ->
                                                appViewModel.openSheet(
                                                    PathState(
                                                        name = VIEWER_HISTORY_SHEET,
                                                        args = mapOf("onlyDay" to date, "budgetOnly" to true),
                                                    )
                                                )
                                            },
                                        )
                                    }
                                    // The original column always kept this gap after the
                                    // calendar block, with or without a calendar.
                                    Spacer(modifier = Modifier.height(spacing.gutter + 20.dp))
                                }

                                AnalyticsCard.SPEND_CATEGORIES -> if (spends.isNotEmpty()) {
                                    SpendCategoriesCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        spends = spends,
                                        currency = currency,
                                        isCategorizing = isCategorizing,
                                        categoryEmojis = categoryEmojis,
                                        caps = categoryCaps,
                                        onCategoryClick = { key ->
                                            appViewModel.openSheet(
                                                PathState(
                                                    name = CATEGORY_HISTORY_SHEET,
                                                    args = mapOf("onlyCategoryKey" to key, "budgetOnly" to true),
                                                )
                                            )
                                        },
                                    )
                                    Spacer(modifier = Modifier.height(spacing.gutter))
                                }

                                AnalyticsCard.CATEGORIES_CHART -> if (spends.isNotEmpty()) {
                                    CategoriesChartCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        spends = spends,
                                        currency = currency,
                                    )
                                    Spacer(modifier = Modifier.height(spacing.gutter))
                                }

                                AnalyticsCard.SPENDS_TREND -> {
                                    val finishDate = finishPeriodDate
                                    if (spends.isNotEmpty() && finishDate != null) {
                                        SpendsTrendCard(
                                            modifier = Modifier.fillMaxWidth(),
                                            spends = spends,
                                            startDate = startPeriodDate,
                                            finishDate = finishDate,
                                            currency = currency,
                                            periods = budgetPeriods,
                                            observedThrough = elapsedEnd,
                                        )
                                        Spacer(modifier = Modifier.height(spacing.gutter))
                                    }
                                }

                                AnalyticsCard.SPENDS_WEEKDAY -> if (spends.isNotEmpty()) {
                                    val finishDate = finishPeriodDate
                                    if (finishDate != null) {
                                        SpendsWeekdayCard(
                                            modifier = Modifier.fillMaxWidth(),
                                            spends = spends,
                                            startDate = startPeriodDate,
                                            finishDate = finishDate,
                                            currency = currency,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(spacing.gutter))
                                }

                                AnalyticsCard.COMPARE_LAST_PERIOD -> if (spends.isNotEmpty()) {
                                    CompareToLastPeriodCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        currentSpent = currentSpent,
                                        archivedTransactions = archivedTransactions,
                                        previousPeriod = previousPeriod,
                                        elapsedDays = elapsedDays,
                                        currency = currency,
                                        defaultAccountId = AccountBalances.defaultAccountId(accounts),
                                    )
                                    Spacer(modifier = Modifier.height(spacing.gutter))
                                }

                                AnalyticsCard.INSIGHTS -> if (spends.isNotEmpty()) {
                                    InsightsSection(
                                        inputs = remember(
                                            startPeriodDate,
                                            finishPeriodDate,
                                            wholeBudget,
                                            transactions,
                                            archivedTransactions,
                                            recurringTemplates,
                                            accountBalances,
                                        ) {
                                            val today = Date()
                                            val spendsNow = transactions.fold(BigDecimal.ZERO) { acc, tx ->
                                                if (tx.type == com.danilkinkin.buckwheat.data.entities.TransactionType.SPENT &&
                                                    !tx.isBudgetMarker
                                                ) {
                                                    acc + tx.value
                                                } else {
                                                    acc
                                                }
                                            }
                                            buildInsightInputs(
                                                today = today,
                                                start = startPeriodDate,
                                                end = finishPeriodDate,
                                                budget = wholeBudget,
                                                spends = transactions,
                                                archived = archivedTransactions,
                                                upcomingBills = upcomingBills(
                                                    recurringTemplates,
                                                    java.time.LocalDate.now(),
                                                ),
                                                subscriptionPriceChanges = com.danilkinkin.buckwheat.analytics.insights.subscriptionPriceChanges(
                                                    transactions,
                                                    recurringTemplates,
                                                ),
                                                runway = runwayInput(
                                                    accountBalances = accountBalances,
                                                    archived = archivedTransactions,
                                                    currentSpent = spendsNow,
                                                    start = startPeriodDate ?: today,
                                                    today = today,
                                                ),
                                            )
                                        },
                                    )
                                    Spacer(modifier = Modifier.height(spacing.gutter))
                                }

                                AnalyticsCard.MOOD -> if (moodTrackingEnabled && spends.isNotEmpty()) {
                                    MoodWidgetCard(
                                        spends = spends,
                                        startDate = startPeriodDate,
                                        endDate = finishPeriodActualDate ?: finishPeriodDate ?: Date(),
                                        onOpen = {
                                            appViewModel.openSheet(PathState(MOOD_ANALYTICS_SHEET))
                                        },
                                    )
                                    Spacer(modifier = Modifier.height(spacing.gutter))
                                }
                            }
                        }
                    }
                }

                if (spends.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            appViewModel.openSheet(PathState(SETTINGS_SECTION_SHEET, mapOf("section" to SettingsSection.REPORTS.key)))
                        },
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                    ) { Text(stringResource(R.string.settings_reports)) }
                }

                if (periodFinished) {
                    Spacer(
                        Modifier
                            .height(60.dp + navigationBarHeight)
                            .fillMaxWidth()
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = navigationBarHeight),
            contentAlignment = Alignment.BottomCenter,
        ) {
            if (periodFinished) {
                PrimaryAction(modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(60.dp)
                    .padding(horizontal = spacing.gutter),
                    onClick = {
                        onCreateNewPeriod()
                        onClose()
                    }) {
                    Text(
                        text = stringResource(R.string.new_period_title),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_forward),
                        contentDescription = null,
                    )
                }
            }
        }
    }
}

@Preview
@Composable
private fun Preview() {
    BuckwheatTheme {
        Analytics()
    }
}

@Composable
internal fun CurrentPeriodActions(
    appViewModel: AppViewModel,
    spendsViewModel: SpendsViewModel,
    activityResultRegistryOwner: ActivityResultRegistryOwner?,
    categoryEmojis: Map<String, String>,
) {
    val transactions by spendsViewModel.periodTransactions.collectAsStateWithLifecycle()
    val wholeBudget by spendsViewModel.budget.collectAsStateWithLifecycle()
    val startPeriodDate by spendsViewModel.startPeriodDate.collectAsStateWithLifecycle()
    val finishPeriodDate by spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()
    val reportContext = LocalContext.current
    val spacing = LocalAppearance.current.spacing
    val displayCurrency by spendsViewModel.currency.collectAsStateWithLifecycle()
    val historyViewModel: AccountsViewModel = hiltViewModel()
    val accounts by historyViewModel.allAccounts.collectAsStateWithLifecycle()
    val history by historyViewModel.paymentHistory.collectAsStateWithLifecycle()
    val scope by spendsViewModel.budgetScope.collectAsStateWithLifecycle()
    val planCurrency by spendsViewModel.budgetCurrency.collectAsStateWithLifecycle()
    val actualEnd by spendsViewModel.finishPeriodActualDate.collectAsStateWithLifecycle()
    var month by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var breakdown by rememberSaveable { mutableStateOf(false) }
    val displayCode = displayCurrency.value.orEmpty()
    var rangeStart by rememberSaveable { mutableStateOf<String?>(null) }
    var rangeEnd by rememberSaveable { mutableStateOf<String?>(null) }
    val from = rangeStart?.let { LocalDate.parse(it) }
    val through = rangeEnd?.let { LocalDate.parse(it) }
    val rangeKey = if (from != null && through != null) "$from-$through" else month
    val currentEnd = listOfNotNull(actualEnd, finishPeriodDate).minOrNull()
    val groups = remember(rangeKey, transactions, history, accounts, displayCode, scope, startPeriodDate, currentEnd, actualEnd) {
        val defaultId = AccountBalances.defaultAccountId(accounts)
        val selected = if (from != null && through != null) {
            val first = from.toDate()
            val after = through.plusDays(1).toDate()
            history.filter { it.date >= first && it.date < after }
        } else month?.let { AccountActivity.thisMonth(history, monthStart(it)) }
            ?: currentReportRows(transactions, scope.accountIds, defaultId, startPeriodDate, currentEnd).filter { row ->
                actualEnd?.let { row.date <= it } ?: true
            }
        val codes = accounts.associate { it.id to it.currencyCode.ifBlank { displayCode } }
        selected.filter { !it.isDeleted && !it.isBudgetMarker && (it.type == TransactionType.SPENT || it.type == TransactionType.INCOME) }
            .groupBy { codes[it.accountId ?: defaultId] ?: displayCode }
    }
    var selectedCode by rememberSaveable(rangeKey) { mutableStateOf<String?>(null) }
    val code = selectedCode?.takeIf { it in groups } ?: displayCode.takeIf { it in groups }
        ?: groups.keys.firstOrNull().orEmpty()
    val currency = if (code == displayCode) displayCurrency else ExtendCurrency.getInstance(code)
    val includeBudget = rangeKey == null && code == displayCode && groups.size == 1 &&
        !isBudgetPaused(planCurrency, displayCode)
    val rows = groups[code].orEmpty()
    val spends = remember(rows) { rows.filter { !it.isBudgetMarker && it.type == TransactionType.SPENT } }
    val report = remember(rangeKey, rows, wholeBudget, startPeriodDate, finishPeriodDate, actualEnd, breakdown, reportContext) {
        val start = from?.toDate() ?: month?.let { monthStart(it) } ?: startPeriodDate
        val end = through?.let { Date(it.plusDays(1).toDate().time - 1) } ?: month?.let { Date(monthStart(YearMonth.parse(it).plusMonths(1).toString()).time - 1) }
            ?: currentEnd
        val result = periodReport(rows, wholeBudget, start, end)
        // Use the same category fallback and localized names as the shared summary.
        val categories = if (!breakdown) emptyList() else categoryTotals(spends).map { (key, amount) ->
            val name = when (key) {
                is CategoryKey.BuiltIn -> reportContext.getString(key.category.labelRes)
                is CategoryKey.Custom -> key.name
            }
            ReportCategory(name, amount)
        }.sortedByDescending { it.total }
        result.copy(categories = categories)
    }
    val hasData = spends.isNotEmpty() || rows.any { !it.isBudgetMarker && it.type == TransactionType.INCOME }
    val exportCSVLaunch = rememberExportCSV(
        activityResultRegistryOwner = activityResultRegistryOwner,
        selectedFileName = rangeKey?.let { "buckwheat-$it" },
        selectedSpends = spends,
    )

    val shareSummaryLaunch = rememberShareSummary(
        appViewModel = appViewModel,
        currency = currency,
        categoryEmojis = categoryEmojis,
        report = report,
        spends = spends,
        includeBudget = includeBudget,
        includeCategories = breakdown,
    )

    val reportLabels = ReportLabels(
        title = stringResource(R.string.report_pdf_title),
        timeline = stringResource(R.string.report_timeline),
        budget = stringResource(R.string.report_budget),
        spent = stringResource(R.string.report_spent),
        remaining = stringResource(R.string.report_remaining),
        income = stringResource(R.string.report_income),
        categories = stringResource(R.string.report_categories),
        currency = currency.value.orEmpty(),
        includeBudget = includeBudget,
    )
    val coroutineScope = rememberCoroutineScope()
    var exportingPdf by remember { mutableStateOf(false) }
    val pdfExportSaved = stringResource(R.string.report_pdf_saved)
    val pdfExportFailed = stringResource(R.string.report_pdf_failed)
    val pdfExportLaunch = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        if (uri != null && !exportingPdf && !NumberDisplayConfig.maskAmounts && hasData) {
            exportingPdf = true
            // Generation and writing can be slow and used to run on the main
            // thread inside this callback, with no error handling at all.
            coroutineScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        check(!NumberDisplayConfig.maskAmounts)
                        val stream = reportContext.contentResolver
                            .openOutputStream(uri)
                            ?: error("Cannot open output stream for $uri")
                        stream.use { PdfReportWriter.write(it, report, reportLabels) }
                    }
                }
                exportingPdf = false
                result.exceptionOrNull()?.let { e ->
                    Log.e("Analytics", "PDF report export failed", e)
                    reportContext.errorForReport = e.stackTraceToString()
                }
                appViewModel.showSnackbar(
                    if (result.isSuccess) pdfExportSaved else pdfExportFailed,
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.gutter, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (picking) {
            MonthPicker(month, monthOptions(month.orEmpty()), { picking = false }, R.string.current_period_exports) {
                rangeStart = null
                rangeEnd = null
                month = it
                picking = false
            }
        }
        Surface(
            shape = com.danilkinkin.buckwheat.ui.featureCardShape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { picking = true },
                        modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_calendar), null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (from != null) stringResource(R.string.report_month)
                            else month?.let { monthLabel(it) } ?: stringResource(R.string.current_period_exports),
                            maxLines = 2,
                        )
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp),
                        onClick = {
                            val first = from ?: month?.let { YearMonth.parse(it).atDay(1) } ?: startPeriodDate.toLocalDate()
                            val last = through ?: month?.let { YearMonth.parse(it).atEndOfMonth() }
                                ?: currentEnd?.toLocalDate() ?: LocalDate.now().coerceAtLeast(first)
                            appViewModel.openSheet(PathState(
                                name = com.danilkinkin.buckwheat.wallet.FINISH_DATE_SELECTOR_SHEET,
                                args = mapOf(
                                    "initialStartDate" to first.toDate(), "initialDate" to last.toDate(),
                                    "disableBeforeDate" to minOf(first.toDate(), history.minOfOrNull { it.date } ?: startPeriodDate),
                                    "disableAfterDate" to maxOf(last.toDate(), history.maxOfOrNull { it.date } ?: Date(), Date()),
                                ),
                                callback = { result ->
                                    val start = result["startDate"] as? Date ?: return@PathState
                                    val end = result["finishDate"] as? Date ?: return@PathState
                                    rangeStart = start.toLocalDate().toString()
                                    rangeEnd = end.toLocalDate().toString()
                                    month = null
                                },
                            ))
                        },
                    ) {
                        Text(
                            if (from != null && through != null) stringResource(
                                R.string.period_range,
                                java.text.DateFormat.getDateInstance().format(from.toDate()),
                                java.text.DateFormat.getDateInstance().format(through.toDate()),
                            ) else stringResource(R.string.choose_dates),
                            maxLines = 2,
                        )
                    }
                }
                if (groups.size > 1) {
                    groups.keys.forEach { key ->
                        androidx.compose.material3.FilterChip(
                            selected = key == code,
                            onClick = { selectedCode = key },
                            label = { Text(key.ifBlank { stringResource(R.string.report_no_currency) }) },
                        )
                    }
                }
                if (hasData) {
                    report.start?.let { start ->
                        Text(
                            stringResource(R.string.period_range, java.text.DateFormat.getDateInstance().format(start),
                                java.text.DateFormat.getDateInstance().format(report.end ?: Date())),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(reportLabels.spent, style = MaterialTheme.typography.labelLarge)
                    Text(
                        numberFormat(reportContext, report.spent, currency, exact = true),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(reportLabels.income + ": " + numberFormat(reportContext, report.income, currency, exact = true))
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(stringResource(R.string.report_breakdown), modifier = Modifier.weight(1f))
                        Switch(checked = breakdown, onCheckedChange = { breakdown = it })
                    }
                    if (breakdown) report.categories.forEach { category ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(category.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(numberFormat(reportContext, category.total, currency, exact = true),
                                style = MaterialTheme.typography.labelLarge)
                        }
                    }
                } else Text(stringResource(R.string.report_no_rows))
            }
        }
        if (NumberDisplayConfig.maskAmounts) {
            com.danilkinkin.buckwheat.settings.RevealAmounts()
            return@Column
        }
        if (!hasData) return@Column
        val filename = "buckwheat-${rangeKey ?: "period"}.pdf"
        ReportActions(
            pdfEnabled = !exportingPdf,
            onPdf = { pdfExportLaunch.launch(filename) },
            onPrint = {
                runCatching {
                    val manager = reportContext.getSystemService(android.content.Context.PRINT_SERVICE) as android.print.PrintManager
                    manager.print(filename, com.danilkinkin.buckwheat.analytics.report.ReportPrinter(
                        filename, report, reportLabels, coroutineScope,
                    ), null)
                }.onFailure { coroutineScope.launch { appViewModel.showSnackbar(pdfExportFailed) } }
            },
            onShare = shareSummaryLaunch,
            spreadsheet = if (spends.isNotEmpty() && activityResultRegistryOwner != null) exportCSVLaunch else null,
            spreadsheetLabel = stringResource(R.string.export_to_csv),
        )
    }

    Spacer(modifier = Modifier.height(spacing.gutter))
}


