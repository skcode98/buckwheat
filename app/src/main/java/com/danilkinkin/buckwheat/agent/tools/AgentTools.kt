package com.danilkinkin.buckwheat.agent.tools

import com.danilkinkin.buckwheat.analytics.SpendForecastCalculator
import com.danilkinkin.buckwheat.analytics.SpendTrendCalculator
import com.danilkinkin.buckwheat.agent.chart.ChartSpec
import com.danilkinkin.buckwheat.agent.chart.ChartSeries
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.data.categories.categoryKey
import com.danilkinkin.buckwheat.data.dao.AccountDao
import com.danilkinkin.buckwheat.data.dao.BudgetPeriodDao
import com.danilkinkin.buckwheat.data.dao.RecurringDao
import com.danilkinkin.buckwheat.data.dao.SavingsGoalDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.archivedWithoutActiveCopies
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.wallet.forecastEndOfPeriodSpend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil

// The FactSheet for one routed question (plan §6): the intent, the currency, the facts as
// JSON, an optional chart spec built from the same numbers, and the trace string persisted
// with the assistant message.
data class FactSheet(
    val intent: AgentIntent,
    val currencyCode: String,
    val facts: JSONObject,
    val chartSpec: ChartSpec? = null,
) {
    val toolTrace: String get() = facts.toString().take(MAX_TRACE_CHARS)

    private companion object {
        const val MAX_TRACE_CHARS = 4000
    }
}

// The 12 deterministic tools from plan §6. DAOs/repository only fetch; all arithmetic is
// SpendAggregator / analytics calculators, and every result is compact JSON (max 50 rows
// per array) so it fits a 1B model's context and the number guard's allowed set.
@Singleton
class AgentTools @Inject constructor(
    private val transactionDao: TransactionDao,
    private val budgetPeriodDao: BudgetPeriodDao,
    private val savingsGoalDao: SavingsGoalDao,
    private val recurringDao: RecurringDao,
    private val accountDao: AccountDao,
    private val spendsRepository: SpendsRepository,
) {

    private companion object {
        // Search result page sent to the model (full count + SQL total still reported).
        const val SEARCH_PAGE_ROWS = 15
    }

    // Aggregation runs off the main thread: callers collect from viewModelScope (Main).
    suspend fun buildFactSheet(routed: RoutedIntent, today: LocalDate = LocalDate.now()): FactSheet =
        withContext(Dispatchers.Default) { buildFactSheetInternal(routed, today) }

    private suspend fun buildFactSheetInternal(routed: RoutedIntent, today: LocalDate = LocalDate.now()): FactSheet {
        val currencyCode = currencyCode()
        val (from, to) = resolveRange(routed, today)
        val base = when (routed.intent) {
            AgentIntent.BUDGET_STATUS, AgentIntent.GENERAL ->
                FactSheet(routed.intent, currencyCode, budgetStatusFacts(today))

            AgentIntent.SPEND_SUMMARY -> {
                val txs = spendsIn(from, to)
                val total = SpendAggregator.total(txs)
                val incomeTotal = SpendAggregator.total(
                    transactionDao.getAllNow(TransactionType.INCOME, from.startMillis(), to.endMillis())
                        .filter { !it.isBudgetMarker },
                )
                val largest = txs.maxByOrNull { it.value }
                val days = ChronoUnit.DAYS.between(from, to) + 1
                val facts = baseRangeFacts(from, to, today)
                    .put("totalSpent", total.asMoneyString())
                    .put("transactionCount", txs.size)
                    .put("averageTransaction", total.divideCount(txs.size).asMoneyString())
                    .put("averagePerDay", total.divide(days.toBigDecimal(), 2, RoundingMode.HALF_UP).asMoneyString())
                    .put("totalIncome", incomeTotal.asMoneyString())
                    .put("net", (incomeTotal - total).asMoneyString())
                    .put("largestExpense", (largest?.value ?: BigDecimal.ZERO).asMoneyString())
                    .put("largestExpenseDate", largest?.date?.toLocalDate()?.toString() ?: "")
                FactSheet(routed.intent, currencyCode, facts)
            }

            AgentIntent.CATEGORY_BREAKDOWN -> {
                val txs = spendsIn(from, to)
                val total = SpendAggregator.total(txs)
                val breakdown = SpendAggregator.categoryBreakdown(txs).take(SpendAggregator.MAX_ROWS)
                val array = JSONArray()
                breakdown.forEach { c ->
                    array.put(
                        JSONObject()
                            .put("category", c.label)
                            .put("total", c.total.asMoneyString())
                            .put("percent", c.total.percentOf(total))
                            .put("count", c.count)
                    )
                }
                val facts = baseRangeFacts(from, to, today)
                    .put("totalSpent", total.asMoneyString())
                    .put("categories", array)
                val chart = breakdown.take(12).takeIf { it.isNotEmpty() }?.let { top ->
                    ChartSpec(
                        kind = "bar",
                        title = "Spending by category",
                        labels = top.map { it.label },
                        series = listOf(
                            ChartSeries("Spent", top.map { it.total.toDouble() })
                        ),
                    )
                }
                FactSheet(routed.intent, currencyCode, facts, chart)
            }

            AgentIntent.DAILY_SERIES -> {
                val txs = spendsIn(from, to)
                val buckets = bucketDaily(txs, from, to)
                val array = JSONArray()
                buckets.forEach { b ->
                    array.put(JSONObject().put("date", b.label).put("total", b.total.asMoneyString()))
                }
                val total = SpendAggregator.total(txs)
                val days = ChronoUnit.DAYS.between(from, to) + 1
                val facts = baseRangeFacts(from, to, today)
                    .put("totalSpent", total.asMoneyString())
                    .put("averageDaily", total.divide(days.toBigDecimal(), 2, RoundingMode.HALF_UP).asMoneyString())
                    .put("days", array)
                FactSheet(routed.intent, currencyCode, facts, chartFromBuckets(buckets, "line", "Daily spending"))
            }

            AgentIntent.TOP_MERCHANTS -> {
                val txs = spendsIn(from, to)
                val merchants = SpendAggregator.topMerchants(txs, routed.limit)
                val array = JSONArray()
                merchants.forEach { m ->
                    array.put(
                        JSONObject()
                            .put("name", m.name)
                            .put("total", m.total.asMoneyString())
                            .put("count", m.count)
                    )
                }
                val facts = baseRangeFacts(from, to, today).put("merchants", array)
                FactSheet(routed.intent, currencyCode, facts)
            }

            AgentIntent.TRANSACTION_SEARCH -> {
                // Comment-only searches run in SQL (no full-table load). Category searches
                // classify in code, so they stay in memory but use a single aggregator pass.
                // Explicit date words scope the search ("panipuri yesterday"). No slots
                // stays all-time: resolveRange() defaults to the budget period, which must
                // not silently narrow a merchant question the user never dated.
                val query = routed.query?.trim().orEmpty()
                val range = if (routed.from != null && routed.to != null) routed.from to routed.to else null
                val (found, foundCount, matchedSpendTotal) = if (routed.category == null && query.isNotEmpty()) {
                    val escaped = escapeLike(query)
                    if (range != null) {
                        val start = range.first.startMillis()
                        val end = range.second.endMillis()
                        Triple(
                            transactionDao.searchByCommentInRange(escaped, start, end, SEARCH_PAGE_ROWS),
                            transactionDao.countByCommentInRange(escaped, start, end),
                            transactionDao.sumSpentByCommentInRange(escaped, start, end),
                        )
                    } else {
                        Triple(
                            transactionDao.searchByComment(escaped, SEARCH_PAGE_ROWS),
                            transactionDao.countByComment(escaped),
                            transactionDao.sumSpentByComment(escaped),
                        )
                    }
                } else {
                    val searched = SpendAggregator.search(allTransactions(), routed.query, routed.category, Int.MAX_VALUE)
                    val matched = if (range != null) {
                        searched.filter { tx ->
                            val day = tx.date.toLocalDate()
                            !day.isBefore(range.first) && !day.isAfter(range.second)
                        }
                    } else searched
                    Triple(
                        matched.take(SEARCH_PAGE_ROWS),
                        matched.size,
                        matched.filter { it.type == TransactionType.SPENT }
                            .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value },
                    )
                }
                val array = JSONArray()
                found.forEach { tx ->
                    array.put(
                        JSONObject()
                            .put("date", tx.date.toLocalDate().toString())
                            .put("comment", tx.comment)
                            .put("amount", tx.value.asMoneyString())
                            .put("type", tx.type.name)
                    )
                }
                // Search anchors on today (+ the explicit range when the user named one)
                // so the model never narrates all-time matches as "yesterday" or
                // "this month". Undated searches carry no from/to on purpose.
                val facts = JSONObject().put("today", today.toString())
                range?.let { facts.put("from", it.first.toString()).put("to", it.second.toString()) }
                facts
                    .put("query", routed.query ?: routed.category?.name ?: "")
                    .put("foundCount", foundCount)
                    .put("totalMatched", matchedSpendTotal.asMoneyString())
                    .put("transactions", array)
                FactSheet(routed.intent, currencyCode, facts)
            }

            AgentIntent.INCOME -> {
                val txs = transactionDao.getAllNow(
                    TransactionType.INCOME,
                    from.startMillis(),
                    to.endMillis(),
                ).filter { !it.isBudgetMarker }
                val total = SpendAggregator.total(txs)
                val days = ChronoUnit.DAYS.between(from, to) + 1
                val facts = baseRangeFacts(from, to, today)
                    .put("totalIncome", total.asMoneyString())
                    .put("incomeCount", txs.size)
                    .put("averageIncome", total.divideCount(txs.size).asMoneyString())
                    .put("averagePerDay", total.divide(days.toBigDecimal(), 2, RoundingMode.HALF_UP).asMoneyString())
                FactSheet(routed.intent, currencyCode, facts)
            }

            AgentIntent.GOALS -> FactSheet(routed.intent, currencyCode, goalsFacts(today))
            AgentIntent.RECURRING -> FactSheet(routed.intent, currencyCode, recurringFacts(today))

            AgentIntent.ADD_TRANSACTION ->
                // Normally intercepted by ChatViewModel's confirm card; if it reaches tools,
                // fall back to budget facts instead of writing anything.
                FactSheet(routed.intent, currencyCode, budgetStatusFacts(today))

            AgentIntent.DELETE_LAST ->
                // Normally intercepted by ChatViewModel (delete + undo); never write from tools.
                FactSheet(routed.intent, currencyCode, budgetStatusFacts(today))

            AgentIntent.CATEGORY_DELTA -> {
                val category = routed.category
                if (category == null) {
                    FactSheet(routed.intent, currencyCode, budgetStatusFacts(today))
                } else {
                    // Explicit date slots win; otherwise compare the current budget
                    // period against the equal-length window right before it.
                    val deltaFrom = routed.from
                        ?: spendsRepository.getStartPeriodDate().first().toLocalDate()
                    val deltaTo = routed.to ?: today
                    val lengthDays = ChronoUnit.DAYS.between(deltaFrom, deltaTo) + 1
                    val previousTo = deltaFrom.minusDays(1)
                    val previousFrom = previousTo.minusDays(lengthDays - 1)
                    fun categoryTotal(rows: List<Transaction>): BigDecimal =
                        SpendAggregator.total(
                            rows.filter { tx ->
                                SpendAggregator.categoryLabel(categoryKey(tx)) == category.name
                            },
                        )
                    val currentTotal = categoryTotal(spendsIn(deltaFrom, deltaTo))
                    // Previous window may be archived already (periods rotate out of the
                    // transactions table), so archived rows in that range count too - but
                    // not archived copies of rows that still exist active.
                    val previousActive = spendsIn(previousFrom, previousTo)
                    val archivedPrevious = budgetPeriodDao.getAllArchivedNow()
                        .filter { tx ->
                            val day = tx.date.toLocalDate()
                            !day.isBefore(previousFrom) && !day.isAfter(previousTo)
                        }
                        .map { it.toTransaction() }
                        .filter { it.type == TransactionType.SPENT && !it.isBudgetMarker }
                    val archivedPreviousTotal = categoryTotal(
                        archivedWithoutActiveCopies(previousActive, archivedPrevious),
                    )
                    val previousTotal = categoryTotal(previousActive) + archivedPreviousTotal
                    val percentChange = if (previousTotal > BigDecimal.ZERO) {
                        currentTotal.subtract(previousTotal)
                            .multiply(BigDecimal(100))
                            .divide(previousTotal, 2, RoundingMode.HALF_UP)
                            .asDouble()
                    } else {
                        null
                    }
                    val facts = baseRangeFacts(deltaFrom, deltaTo, today)
                        .put("category", category.name)
                        .put("currentTotal", currentTotal.asMoneyString())
                        .put("previousTotal", previousTotal.asMoneyString())
                    if (percentChange != null) facts.put("percentChange", percentChange)
                    val chart = ChartSpec(
                        kind = "bar",
                        title = "${category.name} spending compared",
                        labels = listOf("Previous", "Current"),
                        series = listOf(
                            ChartSeries(
                                "Spent",
                                listOf(previousTotal.toDouble(), currentTotal.toDouble()),
                            ),
                        ),
                    )
                    FactSheet(routed.intent, currencyCode, facts, chart)
                }
            }

            AgentIntent.WHAT_IF -> {
                val from30 = today.minusDays(29)
                val result = SpendAggregator.whatIf(
                    spendsIn(from30, today),
                    routed.category,
                    routed.percent ?: 10.0,
                    today,
                )
                val baseSavings = monthlySavings(today)
                val withCutSavings = baseSavings + result.savingFromCut
                val facts = JSONObject()
                    .put("today", today.toString())
                    .put("windowFrom", from30.toString())
                    .put("windowTo", today.toString())
                    .put("category", result.categoryLabel)
                    .put("cutPercent", routed.percent ?: 10.0)
                    .put("windowSpend", result.windowSpend.asMoneyString())
                    .put("savingFromCut", result.savingFromCut.asMoneyString())
                    .put("monthlySavings", baseSavings.asMoneyString())
                    .put("monthlySavingsWithCut", withCutSavings.asMoneyString())
                savingsGoalDao.getAllNow().firstOrNull { !it.completed }?.let { goal ->
                    val remaining = goal.targetAmount - goal.currentAmount
                    facts.put("goalName", goal.name)
                    facts.put("goalRemaining", remaining.asMoneyString())
                    if (baseSavings > BigDecimal.ZERO && remaining > BigDecimal.ZERO) {
                        facts.put(
                            "etaMonthsNow",
                            ceil(remaining.divide(baseSavings, 4, RoundingMode.HALF_UP).toDouble()),
                        )
                    }
                    if (withCutSavings > BigDecimal.ZERO && remaining > BigDecimal.ZERO) {
                        facts.put(
                            "etaMonthsWithCut",
                            ceil(remaining.divide(withCutSavings, 4, RoundingMode.HALF_UP).toDouble()),
                        )
                    }
                }
                val withCutSpend = (result.windowSpend - result.savingFromCut).max(BigDecimal.ZERO)
                FactSheet(
                    routed.intent,
                    currencyCode,
                    facts,
                    chartFromBuckets(
                        listOf(Bucket("Now", result.windowSpend), Bucket("With cut", withCutSpend)),
                        "bar",
                        "Last 30 days: now vs with cut",
                    ),
                )
            }

            AgentIntent.FORECAST -> {
                val periodStart = spendsRepository.getStartPeriodDate().first().toLocalDate()
                val periodFinish = spendsRepository.getFinishPeriodDate().first()?.toLocalDate() ?: today
                val all = transactionDao.getAllNow(
                    TransactionType.SPENT,
                    periodStart.startMillis(),
                    periodFinish.endMillis(),
                )
                val forecast = SpendForecastCalculator.calculateForecast(all, periodStart, periodFinish, today)
                val spent = spendsRepository.getPeriodSpent().first()
                val budget = spendsRepository.getBudget().first()
                val facts = JSONObject()
                    .put("today", today.toString())
                    .put("periodStart", periodStart.toString())
                    .put("periodFinish", periodFinish.toString())
                    .put("projectedTotal", forecast.projectedTotal.asMoneyString())
                    .put("projectedLow", forecast.projectedLow.asMoneyString())
                    .put("projectedHigh", forecast.projectedHigh.asMoneyString())
                    .put("dailyAverage", forecast.dailyAverage.asMoneyString())
                    .put("spentSoFar", forecast.spentSoFar.asMoneyString())
                    .put("daysElapsed", forecast.daysElapsed)
                    .put("daysRemaining", forecast.daysRemaining)
                    .put("confidence", forecast.confidence)
                    .put("trend", forecast.trend)
                    .put("budget", budget.asMoneyString())
                    .put("spentPercent", spent.percentOf(budget))
                val lastIncomeDate = transactionDao.lastIncomeDateMillis()?.let { java.util.Date(it).toLocalDate() }
                SpendAggregator.nextPayday(lastIncomeDate, today)?.let { payday ->
                    val daysToPayday = ChronoUnit.DAYS.between(today, payday)
                    facts.put("nextPayday", payday.toString())
                    facts.put("daysToPayday", daysToPayday)
                    facts.put(
                        "expectedSpendByPayday",
                        forecast.dailyAverage.multiply(BigDecimal(daysToPayday)).asMoneyString(),
                    )
                }
                val clampedTo = today.coerceIn(periodStart, periodFinish)
                val buckets = bucketDaily(all, periodStart, clampedTo)
                FactSheet(
                    routed.intent,
                    currencyCode,
                    facts,
                    chartFromBuckets(buckets, "line", "Daily spending this period"),
                )
            }

            AgentIntent.COMPARE_PERIODS -> {
                val lengthDays = ChronoUnit.DAYS.between(from, to) + 1
                val previousTo = from.minusDays(1)
                val previousFrom = previousTo.minusDays(lengthDays - 1)
                val currentTotal = SpendAggregator.total(spendsIn(from, to))
                // Previous window may already be archived (periods rotate out of the
                // active table) — include archived rows like CATEGORY_DELTA does, but
                // drop archived copies of rows that still exist active.
                val previousActive = spendsIn(previousFrom, previousTo)
                val archivedPrevious = budgetPeriodDao.getAllArchivedNow()
                    .filter { tx ->
                        val day = tx.date.toLocalDate()
                        !day.isBefore(previousFrom) && !day.isAfter(previousTo)
                    }
                    .map { it.toTransaction() }
                val archivedPreviousTotal =
                    archivedWithoutActiveCopies(previousActive, archivedPrevious)
                        .filter { it.type == TransactionType.SPENT && !it.isBudgetMarker }
                        .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
                val previousTotal = SpendAggregator.total(previousActive) +
                    archivedPreviousTotal
                val percentChange = if (previousTotal > BigDecimal.ZERO) {
                    currentTotal.subtract(previousTotal)
                        .multiply(BigDecimal(100))
                        .divide(previousTotal, 2, RoundingMode.HALF_UP)
                        .asDouble()
                } else {
                    null
                }
                val facts = baseRangeFacts(from, to, today)
                    .put("currentTotal", currentTotal.asMoneyString())
                    .put("previousTotal", previousTotal.asMoneyString())
                    .put("previousFrom", previousFrom.toString())
                    .put("previousTo", previousTo.toString())
                if (percentChange != null) facts.put("percentChange", percentChange)
                val chart = ChartSpec(
                    kind = "bar",
                    title = "Spending compared",
                    labels = listOf("Previous", "Current"),
                    series = listOf(
                        ChartSeries(
                            "Spent",
                            listOf(previousTotal.toDouble(), currentTotal.toDouble()),
                        )
                    ),
                )
                FactSheet(routed.intent, currencyCode, facts, chart)
            }

            AgentIntent.PERIOD_LIST -> {
                val periods = budgetPeriodDao.getAllNow()
                    .sortedByDescending { it.startDate.time }
                    .take(SpendAggregator.MAX_ROWS)
                val array = JSONArray()
                periods.forEach { p ->
                    array.put(
                        JSONObject()
                            .put("start", p.startDate.toLocalDate().toString())
                            .put("finish", p.finishDate.toLocalDate().toString())
                            .put("budget", p.budget.asMoneyString())
                            .put("spent", p.totalSpent.asMoneyString())
                    )
                }
                FactSheet(
                    routed.intent,
                    currencyCode,
                    JSONObject().put("today", today.toString()).put("periods", array),
                )
            }

            AgentIntent.TREND -> {
                val txs = transactionDao.getAllNow(
                    TransactionType.SPENT,
                    from.startMillis(),
                    to.endMillis(),
                )
                val trend = SpendTrendCalculator.computeTrend(txs, from, to)
                val facts = baseRangeFacts(from, to, today)
                    .put("direction", trend.direction)
                    .put("rate", trend.rate)
                    .put("ratePercent", trend.ratePercent)
                    .put("averageDaily", trend.averageDaily)
                    .put("pointCount", trend.pointCount)
                FactSheet(routed.intent, currencyCode, facts)
            }

            AgentIntent.BIGGEST_EXPENSE -> {
                val txs = spendsIn(from, to)
                val biggest = txs.maxByOrNull { it.value }
                val facts = baseRangeFacts(from, to, today)
                    .put("totalSpent", SpendAggregator.total(txs).asMoneyString())
                    .put("transactionCount", txs.size)
                if (biggest != null) {
                    facts.put("amount", biggest.value.asMoneyString())
                        .put("comment", biggest.comment)
                        .put("date", biggest.date.toLocalDate().toString())
                }
                FactSheet(routed.intent, currencyCode, facts)
            }

            AgentIntent.YEAR_REVIEW -> { 
                val year = routed.from?.year ?: today.year 
                val spends = transactionDao.getAllNow( 
                    TransactionType.SPENT, 
                    LocalDate.of(year, 1, 1).startMillis(), 
                    LocalDate.of(year, 12, 31).endMillis(), 
                ).filter { !it.isBudgetMarker } 
                val incomes = transactionDao.getAllNow( 
                    TransactionType.INCOME, 
                    LocalDate.of(year, 1, 1).startMillis(), 
                    LocalDate.of(year, 12, 31).endMillis(), 
                ).filter { !it.isBudgetMarker } 
                val active = spends + incomes
                val archived = budgetPeriodDao.getAllArchivedNow().map { it.toTransaction() }
                    .filter { it.date.toLocalDate().year == year }
                val review = SpendAggregator.yearReview(
                    active + archivedWithoutActiveCopies(active, archived),
                    year,
                )
                val facts = JSONObject()
                    .put("today", today.toString())
                    .put("year", review.year)
                    .put("totalSpent", review.totalSpent.asMoneyString())
                    .put("totalIncome", review.totalIncome.asMoneyString())
                    .put("transactionCount", review.transactionCount)
                    .put("topCategory", review.topCategoryLabel ?: "")
                    .put("topCategoryTotal", review.topCategoryTotal.asMoneyString())
                    .put("biggestDay", review.biggestDay?.toString() ?: "")
                    .put("biggestDayTotal", review.biggestDayTotal.asMoneyString())
                    .put("topMerchant", review.topMerchantName ?: "")
                    .put("topMerchantTotal", review.topMerchantTotal.asMoneyString())
                val chart = if (review.totalSpent > BigDecimal.ZERO) {
                    ChartSpec(
                        kind = "bar",
                        title = "$year monthly spending",
                        labels = listOf(
                            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
                            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
                        ),
                        series = listOf(
                            ChartSeries("Spending", review.monthlyTotals.map { it.toDouble() }),
                        ),
                    )
                } else {
                    null
                }
                FactSheet(routed.intent, currencyCode, facts, chart)
            }

            AgentIntent.ACCOUNT_BALANCE -> { 
                val accounts = accountDao.getAllNow() 
                // List-based calculate(), not calculateFromTotals(): aggregated SQL totals
                // cannot dedupe archived copies that still exist as active rows (see
                // AccountBalances.calculate), which would double-count archived money.
                val balances = AccountBalances.calculate(
                    accounts,
                    transactionDao.getAllNow(),
                    budgetPeriodDao.getAllArchivedNow(),
                )
                val array = JSONArray()
                var total = BigDecimal.ZERO
                accounts.forEach { account ->
                    val balance = balances[account.id] ?: account.initialBalance
                    if (!account.archived) total += balance
                    array.put(
                        JSONObject()
                            .put("name", account.name)
                            .put("type", account.type.name)
                            .put("balance", balance.asMoneyString())
                            .put("archived", account.archived)
                    )
                }
                val facts = JSONObject()
                    .put("accounts", array)
                    .put("totalBalance", total.asMoneyString())
                FactSheet(routed.intent, currencyCode, facts)
            }
        }

        // The DB context pack is only needed where the intent facts alone cannot
        // answer (open-ended GENERAL questions and merchant searches). Attaching it
        // to every intent duplicated totals and blew the small model's context.
        if (routed.intent != AgentIntent.GENERAL &&
            routed.intent != AgentIntent.TRANSACTION_SEARCH
        ) {
            return base
        }
        val enrichedFacts = JSONObject(base.facts.toString())
            .put("context", contextPack(today))
        return base.copy(facts = enrichedFacts)
    }

    // Snapshot of user's real DB for model context. Uses full DB for totals/balances
    // (read-only DAOs) but keeps prompt payload bounded (counts/top-N/recent-N) so
    private suspend fun contextPack(today: LocalDate): JSONObject {
        val budget = spendsRepository.getBudget().first()
        val spent = spendsRepository.getPeriodSpent().first()
        val periodStart = spendsRepository.getStartPeriodDate().first().toLocalDate()
        val periodFinish = spendsRepository.getFinishPeriodDate().first()?.toLocalDate() ?: today

        val from30 = today.minusDays(29)
        val spends30 = spendsIn(from30, today)
        val income30 = transactionDao.getAllNow(
            TransactionType.INCOME,
            from30.startMillis(),
            today.endMillis(),
        ).filter { !it.isBudgetMarker }

        val categoryArray = JSONArray()
        SpendAggregator.categoryBreakdown(spends30).take(5).forEach { c ->
            categoryArray.put(
                JSONObject().put("category", c.label).put("total", c.total.asMoneyString())
            )
        }
        val merchantArray = JSONArray()
        SpendAggregator.topMerchants(spends30, 5).forEach { m ->
            merchantArray.put(
                JSONObject()
                    .put("name", m.name)
                    .put("total", m.total.asMoneyString())
                    .put("count", m.count)
            )
        }
        // SQL aggregates for balances/all-time stats (no full-history load); prompt bounded slice.
        val recentArray = JSONArray()
        transactionDao.getRecentNow(10).forEach { tx ->
            recentArray.put(
                JSONObject()
                    .put("date", tx.date.toLocalDate().toString())
                    .put("comment", tx.comment.trim().take(32))
                    .put("amount", tx.value.asMoneyString())
                    .put("type", tx.type.name)
            )
        }

        val accounts = accountDao.getAllNow()
        val balances = AccountBalances.calculate(
            accounts,
            transactionDao.getAllNow(),
            budgetPeriodDao.getAllArchivedNow(),
        )
        val accountArray = JSONArray()
        accounts.filter { !it.archived }.take(8).forEach { account ->
            accountArray.put(
                JSONObject()
                    .put("name", account.name)
                    .put("balance", (balances[account.id] ?: account.initialBalance).asMoneyString())
            )
        }
        val thisMonthStart = java.time.YearMonth.from(today).atDay(1)
        val lastMonth = java.time.YearMonth.from(today).minusMonths(1)
        val spentThisMonth = SpendAggregator.total(spendsIn(thisMonthStart, today))
        val spentLastMonth = SpendAggregator.total(
            spendsIn(lastMonth.atDay(1), lastMonth.atEndOfMonth()),
        )

        val forecast = runCatching {
            SpendForecastCalculator.calculateForecast(
                spendsIn(periodStart, periodFinish), periodStart, periodFinish, today,
            )
        }.getOrNull()

        val allTimeSpent = transactionDao.sumByTypeNow(TransactionType.SPENT)
        val allTimeIncome = transactionDao.sumByTypeNow(TransactionType.INCOME)

        val goals = savingsGoalDao.getAllNow()
        val goalsArray = JSONArray()
        goals.filter { !it.completed }.take(3).forEach { g ->
            goalsArray.put(
                JSONObject()
                    .put("name", g.name)
                    .put("target", g.targetAmount.asMoneyString())
                    .put("current", g.currentAmount.asMoneyString())
            )
        }
        val recurringCount = recurringDao.getAllNow().size
        val periodCount = budgetPeriodDao.getAllNow().size

        return JSONObject()
            .put("today", today.toString())
            .put("periodBudget", budget.asMoneyString())
            .put("periodSpent", spent.asMoneyString())
            .put("periodRemaining", (budget - spent).asMoneyString())
            .put("periodStart", periodStart.toString())
            .put("periodFinish", periodFinish.toString())
            .put("daysRemaining", ChronoUnit.DAYS.between(today, periodFinish).coerceAtLeast(0))
            .put("spentLast30Days", SpendAggregator.total(spends30).asMoneyString())
            .put("incomeLast30Days", SpendAggregator.total(income30).asMoneyString())
            .put("windowDays", 30)
            .put("topCategories", categoryArray)
            .put("topMerchants", merchantArray)
            .put("recentTransactions", recentArray)
            .put("accounts", accountArray)
            .put("accountCount", accounts.count { !it.archived })
            .put("activeGoals", goalsArray)
            .put("goalCount", goals.size)
            .put("recurringTemplateCount", recurringCount)
            .put("budgetPeriodCount", periodCount)
            .put("spentThisMonth", spentThisMonth.asMoneyString())
            .put("spentLastMonth", spentLastMonth.asMoneyString())
            .put("transactionCountAllTime", transactionDao.countAllNow())
            .put("allTimeSpent", allTimeSpent.asMoneyString())
            .put("allTimeIncome", allTimeIncome.asMoneyString())
            .put(
                "forecastProjectedTotal",
                forecast?.projectedTotal?.asMoneyString() ?: JSONObject.NULL,
            )
    }

    // ── individual fact builders ─────────────────────────────────────────────────────

    private suspend fun budgetStatusFacts(today: LocalDate): JSONObject {
        val budget = spendsRepository.getBudget().first()
        val spent = spendsRepository.getPeriodSpent().first()
        val dailyBudget = spendsRepository.getDailyBudget().first()
        val startDate = spendsRepository.getStartPeriodDate().first()
        val finishDate = spendsRepository.getFinishPeriodDate().first()
        val facts = JSONObject()
            .put("today", today.toString())
            .put("budget", budget.asMoneyString())
            .put("spent", spent.asMoneyString())
            .put("remaining", budget.subtract(spent).asMoneyString())
            .put("spentPercent", spent.percentOf(budget))
            .put("dailyBudget", dailyBudget.asMoneyString())
            .put("periodStart", startDate.toLocalDate().toString())
            .put("periodFinish", finishDate?.toLocalDate()?.toString() ?: today.toString())

        val finish = finishDate ?: return facts
        forecastEndOfPeriodSpend(
            budget,
            spent,
            startDate,
            finish,
            java.util.Date.from(today.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()),
        )
            ?.let { forecast ->
                facts.put("forecastProjectedTotal", forecast.projectedTotal.asMoneyString())
                facts.put("forecastProjectedPercent", forecast.projectedPercent.asDouble())
            }
        return facts
    }

    private suspend fun goalsFacts(today: LocalDate): JSONObject {
        val goals = savingsGoalDao.getAllNow().take(SpendAggregator.MAX_ROWS)
        val monthlySavings = monthlySavings(today)
        val array = JSONArray()
        goals.forEach { goal ->
            val remaining = goal.targetAmount - goal.currentAmount
            val obj = JSONObject()
                .put("name", goal.name)
                .put("target", goal.targetAmount.asMoneyString())
                .put("current", goal.currentAmount.asMoneyString())
                .put("remaining", remaining.asMoneyString())
                .put("percent", goal.currentAmount.percentOf(goal.targetAmount))
                .put("completed", goal.completed)
            if (monthlySavings > BigDecimal.ZERO && remaining > BigDecimal.ZERO) {
                val etaMonths = ceil(
                    remaining.divide(monthlySavings, 4, RoundingMode.HALF_UP).toDouble()
                )
                obj.put("etaMonths", etaMonths)
            }
            array.put(obj)
        }
        return JSONObject()
            .put("goals", array)
            .put("monthlySavings", monthlySavings.asMoneyString())
    }

    // Net saving over the last 30 days: income minus spend. Used only for goal ETAs.
    private suspend fun monthlySavings(today: LocalDate): BigDecimal {
        val from = today.minusDays(29)
        val income = transactionDao.getAllNow(
            TransactionType.INCOME,
            from.startMillis(),
            today.endMillis(),
        ).filter { !it.isBudgetMarker }
        val spent = transactionDao.getAllNow(
            TransactionType.SPENT,
            from.startMillis(),
            today.endMillis(),
        )
        return SpendAggregator.total(income) - SpendAggregator.total(spent)
    }

    private suspend fun recurringFacts(today: LocalDate): JSONObject {
        val templates = recurringDao.getAllNow().take(SpendAggregator.MAX_ROWS)
        val templateArray = JSONArray()
        templates.forEach { t ->
            templateArray.put(
                JSONObject()
                    .put("comment", t.comment)
                    .put("amount", t.amount.asMoneyString())
                    .put("dayOfMonth", t.dayOfMonth)
                    .put("enabled", t.enabled)
            )
        }

        // Detect likely repeats the user has not set up: at least 3 spends with the same
        // comment within 90 days whose amounts stay within 5% of each other.
        val from = today.minusDays(89)
        val recent = transactionDao.getAllNow(
            TransactionType.SPENT,
            from.startMillis(),
            today.endMillis(),
        )
        val detectedArray = JSONArray()
        recent
            .groupBy { it.comment.trim().lowercase() }
            .filter { (comment, txs) -> comment.isNotEmpty() && txs.size >= 3 }
            .forEach { (comment, txs) ->
                val amounts = txs.map { it.value }
                val min = amounts.min()
                val max = amounts.max()
                val withinFivePercent = min <= BigDecimal.ZERO ||
                    (max - min).multiply(BigDecimal(100)) <= min.multiply(BigDecimal(5))
                if (withinFivePercent) {
                    val average = amounts.fold(BigDecimal.ZERO) { a, b -> a + b }
                        .divide(txs.size.toBigDecimal(), 2, RoundingMode.HALF_UP)
                    detectedArray.put(
                        JSONObject()
                            .put("comment", txs.first().comment.trim())
                            .put("amount", average.asMoneyString())
                            .put("count", txs.size)
                    )
                }
            }

        return JSONObject()
            .put("templates", templateArray)
            .put("detected", detectedArray)
    }

    // ── helpers ──────────────────────────────────────────────────────────────────────

    private suspend fun currencyCode(): String =
        spendsRepository.getCurrency().first().value ?: ""

    private suspend fun resolveRange(routed: RoutedIntent, today: LocalDate): Pair<LocalDate, LocalDate> {
        val from = routed.from
        val to = routed.to
        if (from != null && to != null) return from to to

        val periodStart = spendsRepository.getStartPeriodDate().first().toLocalDate()
        val periodFinish = spendsRepository.getFinishPeriodDate().first()?.toLocalDate() ?: today
        val effectiveTo = minOf(periodFinish, today).let { if (it < periodStart) periodStart else it }
        return periodStart to effectiveTo
    }

    private suspend fun spendsIn(from: LocalDate, to: LocalDate): List<Transaction> =
        transactionDao.getAllNow(TransactionType.SPENT, from.startMillis(), to.endMillis())

    private suspend fun allTransactions(): List<Transaction> = transactionDao.getAllNow()

    // Escape LIKE wildcards so user text is matched literally (SQL uses ESCAPE '\').
    private fun escapeLike(raw: String): String =
        raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    private fun baseRangeFacts(from: LocalDate, to: LocalDate, today: LocalDate): JSONObject =
        JSONObject()
            .put("today", today.toString())
            .put("from", from.toString())
            .put("to", to.toString())

    private data class Bucket(val label: String, val total: BigDecimal)

    // Daily buckets for ranges up to 50 days, weekly buckets beyond that, so the fact
    // array stays within the row cap from plan §6.
    private fun bucketDaily(
        transactions: List<Transaction>,
        from: LocalDate,
        to: LocalDate,
    ): List<Bucket> {
        val days = ChronoUnit.DAYS.between(from, to) + 1
        return if (days <= 50) {
            SpendAggregator.dailySeries(transactions, from, to)
                .map { Bucket(it.day.toString(), it.total) }
        } else {
            val daily = SpendAggregator.dailySeries(transactions, from, to)
            daily.chunked(7).map { week ->
                Bucket(
                    label = week.first().day.toString(),
                    total = week.fold(BigDecimal.ZERO) { acc, d -> acc + d.total },
                )
            }
        }
    }

    // Charts are capped at 12 categories by the parser; wider ranges chunk into 12 groups.
    private fun chartFromBuckets(buckets: List<Bucket>, kind: String, title: String): ChartSpec? {
        if (buckets.isEmpty()) return null
        val grouped = if (buckets.size <= 12) {
            buckets
        } else {
            val chunkSize = ceil(buckets.size / 12.0).toInt()
            buckets.chunked(chunkSize).map { chunk ->
                Bucket(
                    label = chunk.first().label,
                    total = chunk.fold(BigDecimal.ZERO) { acc, b -> acc + b.total },
                )
            }
        }
        return ChartSpec(
            kind = kind,
            title = title,
            labels = grouped.map { it.label },
            series = listOf(ChartSeries("Spent", grouped.map { it.total.toDouble() })),
        )
    }

    private fun BigDecimal.asDouble(): Double = setScale(2, RoundingMode.HALF_UP).toDouble()

    // Money goes into the FactSheet as a scale-2 string so no cent precision is lost
    // through Double; NumberGuard/template helpers parse numeric strings back.
    private fun BigDecimal.asMoneyString(): String = setScale(2, RoundingMode.HALF_UP).toPlainString()

    private fun BigDecimal.percentOf(total: BigDecimal): Double =
        if (total <= BigDecimal.ZERO) {
            0.0
        } else {
            multiply(BigDecimal(100)).divide(total, 1, RoundingMode.HALF_UP).toDouble()
        }

    private fun BigDecimal.divideCount(count: Int): BigDecimal =
        if (count <= 0) {
            BigDecimal.ZERO
        } else {
            divide(count.toBigDecimal(), 2, RoundingMode.HALF_UP)
        }

    private fun LocalDate.startMillis(): Long =
        atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun LocalDate.endMillis(): Long =
        plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() - 1
}
