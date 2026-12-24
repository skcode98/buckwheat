package com.danilkinkin.buckwheat.analytics

import android.util.Log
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
import androidx.compose.material3.Button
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
import com.danilkinkin.buckwheat.data.categories.SpendCategoriesViewModel
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.errorForReport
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
import com.danilkinkin.buckwheat.util.countDaysToToday
import com.danilkinkin.buckwheat.analytics.insights.InsightsSection
import com.danilkinkin.buckwheat.analytics.insights.buildInsightInputs
import com.danilkinkin.buckwheat.analytics.insights.runwayInput
import com.danilkinkin.buckwheat.analytics.insights.upcomingBills
import com.danilkinkin.buckwheat.analytics.report.PdfReportWriter
import com.danilkinkin.buckwheat.analytics.report.ReportLabels
import com.danilkinkin.buckwheat.analytics.report.periodReport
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
    val transactions by spendsViewModel.periodTransactions.collectAsStateWithLifecycle()
    // Scoped to the plan's accounts for every budget metric/chart; history keeps all rows.
    val spends by spendsViewModel.periodBudgetSpends.collectAsStateWithLifecycle()
    val wholeBudget by spendsViewModel.budget.collectAsStateWithLifecycle()
    val dailyBudget by spendsViewModel.dailyBudget.collectAsStateWithLifecycle()
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
    val startPeriodDate by spendsViewModel.startPeriodDate.collectAsStateWithLifecycle()
    val finishPeriodDate by spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()
    val budgetPeriods by spendsViewModel.budgetPeriods.collectAsStateWithLifecycle()
    val archivedTransactions by spendsViewModel.archivedTransactions.collectAsStateWithLifecycle()
    val recurringTemplates by spendsViewModel.recurringTemplates.collectAsStateWithLifecycle()
    val accountBalances by spendsViewModel.accountBalances.collectAsStateWithLifecycle()
    val accounts by spendsViewModel.accounts.collectAsStateWithLifecycle()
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
    val elapsedDays = remember(startPeriodDate) {
        countDaysToToday(startPeriodDate).coerceAtLeast(1)
    }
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

    val finishPeriodActualDate by spendsViewModel.finishPeriodActualDate.collectAsStateWithLifecycle()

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

                                AnalyticsCard.REST_AND_DAYS -> if (spends.isNotEmpty()) {
                                    Row(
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
                                    Row(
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
                                    )
                                    Spacer(modifier = Modifier.height(spacing.gutter + 20.dp))
                                }

                                AnalyticsCard.SPENDS_CALENDAR -> if (spends.isNotEmpty() && !afterMigrationToTransactions.value) {
                                    if (finishPeriodDate != null) {
                                        SpendsCalendar(
                                            modifier = Modifier.zIndex(-1f),
                                            budget = wholeBudget,
                                            transactions = transactions,
                                            startDate = startPeriodDate,
                                            finishDate = finishPeriodDate!!,
                                            actualFinishDate = finishPeriodActualDate,
                                            currency = currency,
                                            dailyBudget = dailyBudget,
                                            onDayClick = { date ->
                                                appViewModel.openSheet(
                                                    PathState(
                                                        name = VIEWER_HISTORY_SHEET,
                                                        args = mapOf("onlyDay" to date),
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
                                                    args = mapOf("onlyCategoryKey" to key),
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

                                AnalyticsCard.SPENDS_TREND -> if (spends.isNotEmpty() && finishPeriodDate != null) {
                                    SpendsTrendCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        spends = spends,
                                        startDate = startPeriodDate,
                                        finishDate = finishPeriodDate!!,
                                        currency = currency,
                                        periods = budgetPeriods,
                                    )
                                    Spacer(modifier = Modifier.height(spacing.gutter))
                                }

                                AnalyticsCard.SPENDS_WEEKDAY -> if (spends.isNotEmpty()) {
                                    if (finishPeriodDate != null) {
                                        SpendsWeekdayCard(
                                            modifier = Modifier.fillMaxWidth(),
                                            spends = spends,
                                            startDate = startPeriodDate,
                                            finishDate = finishPeriodDate!!,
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
                                }
                            }
                        }
                    }
                }

                if (spends.isNotEmpty()) {
                    val exportCSVLaunch = rememberExportCSV(
                        activityResultRegistryOwner = activityResultRegistryOwner
                    )

                    val shareSummaryLaunch = rememberShareSummary(
                        appViewModel = appViewModel,
                        spendsViewModel = spendsViewModel,
                        categoryEmojis = categoryEmojis,
                    )

                    val reportLabels = ReportLabels(
                        title = stringResource(R.string.report_pdf_title),
                        budget = stringResource(R.string.report_budget),
                        spent = stringResource(R.string.report_spent),
                        remaining = stringResource(R.string.report_remaining),
                        income = stringResource(R.string.report_income),
                        categories = stringResource(R.string.report_categories),
                    )
                    val coroutineScope = rememberCoroutineScope()
                    var exportingPdf by remember { mutableStateOf(false) }
                    val pdfExportSaved = stringResource(R.string.report_pdf_saved)
                    val pdfExportFailed = stringResource(R.string.report_pdf_failed)
                    val pdfExportLaunch = rememberLauncherForActivityResult(
                        ActivityResultContracts.CreateDocument("application/pdf"),
                    ) { uri ->
                        if (uri != null && !exportingPdf) {
                            exportingPdf = true
                            // Generation and writing can be slow and used to run on the main
                            // thread inside this callback, with no error handling at all.
                            coroutineScope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val report = periodReport(
                                            transactions = transactions,
                                            budget = wholeBudget,
                                            start = startPeriodDate,
                                            end = finishPeriodDate,
                                        )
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedButton(
                                onClick = { exportCSVLaunch() },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 56.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_file_download),
                                    contentDescription = null,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.export_to_csv),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = { pdfExportLaunch.launch("buckwheat-report.pdf") },
                                enabled = !exportingPdf,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 56.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.report_pdf),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = { shareSummaryLaunch() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_share),
                                contentDescription = null,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.share_summary),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(spacing.gutter))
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
                Button(modifier = Modifier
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
