package com.danilkinkin.buckwheat.widget

import android.content.Context
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.accounts.PaymentMethod
import com.danilkinkin.buckwheat.accounts.methodChoices
import com.danilkinkin.buckwheat.accounts.preferredMethod
import com.danilkinkin.buckwheat.analytics.SafeToSpend
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.budget.budgetAccountIdsStoreKey
import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.data.categories.*
import com.danilkinkin.buckwheat.data.entities.*
import com.danilkinkin.buckwheat.di.DatabaseModule
import com.danilkinkin.buckwheat.settings.buildLeftoverLog
import com.danilkinkin.buckwheat.settings.nearestGoal
import com.danilkinkin.buckwheat.settings.nextCardDue
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.util.*
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Date

internal fun CategoryKey.label(context: Context) = when (this) {
    is CategoryKey.BuiltIn -> context.getString(category.labelRes)
    is CategoryKey.Custom -> name
}

internal fun CategoryKey.filterKey() = when (this) {
    is CategoryKey.BuiltIn -> category.name
    is CategoryKey.Custom -> name
}

internal fun TileOptions.matches(tx: Transaction, defaultId: Long?) =
    (account == null || (tx.accountId ?: defaultId) == account) &&
        (category.isEmpty() || categoryKey(tx).filterKey() == category)

internal suspend fun WidgetReceiver.snapshot(
    context: Context, kind: WidgetKind, options: TileOptions, db: DatabaseModule,
    rows: List<Transaction>, currency: ExtendCurrency, daily: BigDecimal, budget: BigDecimal,
    start: Date, finish: Date?, actual: Date?, active: Boolean, today: LocalDate,
): String {
    val json = JSONObject().put("kind", kind.name).put("options", options.json())
    val lines = JSONArray()
    val routes = JSONArray()
    val hidden = options.hidden
    fun money(value: BigDecimal) = if (hidden) AMOUNT_MASK else numberFormat(context, value, currency)
    fun line(text: String) { lines.put(text) }
    fun headline(text: String) { json.put("value", text) }
    fun progress(value: BigDecimal, total: BigDecimal) {
        if (!hidden && total.signum() > 0) json.put("fraction",
            value.divide(total, 4, RoundingMode.HALF_UP).toDouble().coerceIn(0.0, 1.0))
    }
    val date = DateTimeFormatter.ofPattern("d MMM")
    val filtered = options.category.isNotEmpty() || options.account != null
    val account = options.account?.let { id -> databaseRepository.getAllAccounts().first().find { it.id == id } }
    val scope = listOfNotNull(account?.name ?: options.account?.let { context.getString(R.string.widget_missing) },
        options.category.takeIf { it.isNotEmpty() }
        ?.let { categoryKeyForName(it).label(context) }).joinToString(" · ")
    if (scope.isNotEmpty()) json.put("scope", scope)
    when (kind) {
        WidgetKind.MINIMAL, WidgetKind.QUICK, WidgetKind.DASHBOARD -> {
            if (settingsRepository.isMultiAccountEnabled().first()) {
                val stars = settingsRepository.favourites().first()
                databaseRepository.getAccounts().first().filter { options.account == null || it.id == options.account }
                    .flatMap { a -> a.methodChoices().map { a to it } }
                    .sortedBy { (a, key) -> when {
                        "${a.id}:$key" in stars -> 0
                        a.preferredMethod() == key -> 1
                        else -> 2
                    } }.take(5).forEach { (a, key) ->
                        val method = if (key.startsWith("DEBIT:")) key.substringAfter(':')
                            else context.getString(PaymentMethod.from(key).label)
                        routes.put(JSONObject().put("id", a.id).put("key", key)
                            .put("name", a.name).put("method", method))
                    }
            }
        }
        else -> Unit
    }
    when (kind) {
        WidgetKind.SAVINGS -> {
            val goal = nearestGoal(db.savingsGoalDao().getAllNow())
            if (goal == null) headline(context.getString(R.string.widget_no_goal)) else {
                json.put("scope", goal.name)
                headline(money(goal.targetAmount - goal.currentAmount))
                progress(goal.currentAmount, goal.targetAmount)
                line(context.getString(R.string.widget_goal_target, money(goal.targetAmount)))
                goal.deadline?.let { line(date.format(it.toLocalDate())) }
            }
        }
        WidgetKind.UPCOMING -> {
            val prefs = context.settingsDataStore.data.first()
            val bills = db.recurringDao().getAllNow().filter { it.isEffectivelyActive }.map {
                val label = if (hidden) context.getString(R.string.recurring_payments_title) else it.comment
                it.resolvedNextPaymentDate(today) to "$label · ${money(it.amount)}"
            }
            val cards = databaseRepository.getAccounts().first().filter { it.type == AccountType.CARD }
                .mapNotNull { a -> nextCardDue(a, prefs, today)?.let {
                    it to context.getString(R.string.widget_card_due, a.name)
                } }
            (bills + cards).sortedBy { it.first }.take(8).forEach { (due, text) ->
                line("${date.format(due)}   $text")
            }
            if (lines.length() == 0) headline(context.getString(R.string.widget_empty))
        }
        WidgetKind.WEEKLY -> {
            val days = rows.groupBy { it.date.toLocalDate() }.mapValues { e -> e.value.sumOf { it.value } }
            val values = (13 downTo 0).map { days[today.minusDays(it.toLong())] ?: BigDecimal.ZERO }
            val recent = values.takeLast(7)
            headline(money(recent.reduce(BigDecimal::add)))
            line(context.getString(R.string.widget_previous, money(values.take(7).reduce(BigDecimal::add))))
            if (!hidden) {
                val peak = recent.maxOrNull()?.max(BigDecimal.ONE) ?: BigDecimal.ONE
                json.put("bars", JSONArray(recent.map { it.divide(peak, 4, RoundingMode.HALF_UP).toDouble() }))
            }
        }
        WidgetKind.LEFTOVER -> {
            val days = finish?.let { ChronoUnit.DAYS.between(start.toLocalDate(), it.toLocalDate()) + 1 } ?: 0
            if (days <= 0) headline(context.getString(R.string.widget_period_required)) else {
                val allowance = budget.divide(days.toBigDecimal(), 2, RoundingMode.DOWN)
                val log = buildLeftoverLog(allowance, rows, start, today.toDate(), listOfNotNull(finish, actual).minOrNull(),
                    extraPennies = (budget - allowance * days.toBigDecimal()).movePointRight(2).toLong())
                headline(money(log.total))
                line(context.getString(R.string.widget_saved))
                line(context.getString(R.string.widget_debt, money(log.days.lastOrNull()?.debtOut ?: BigDecimal.ZERO)))
            }
        }
        WidgetKind.MINIMAL, WidgetKind.QUICK -> Unit
        else -> if (!active) headline(context.getString(R.string.widget_period_required)) else {
            val spent = rows.filter { it.date.toLocalDate() == today }.sumOf { it.value }
            val total = rows.sumOf { it.value }
            if (filtered) {
                headline(money(total))
                line(context.getString(R.string.widget_today_spent, money(spent)))
            } else if (kind == WidgetKind.SAFE || kind == WidgetKind.DASHBOARD) {
                val budgetPrefs = context.budgetDataStore.data.first()
                val scopeIds = parseAccountIds(budgetPrefs[budgetAccountIdsStoreKey].orEmpty())
                val defaultAccountId = AccountBalances.defaultAccountId(
                    databaseRepository.getAllAccounts().first(),
                )
                val recurring = if (isAccountInBudgetScope(null, scopeIds, defaultAccountId)) {
                    db.recurringDao().getAllNow()
                } else {
                    emptyList()
                }
                val safe = SafeToSpend.calculate(
                    budget = budget,
                    periodSpent = databaseRepository.getPeriodSpent().first(),
                    spentToday = databaseRepository.getSpentFromDailyBudget().first(),
                    upcomingRecurringTotal = SafeToSpend.upcomingRecurringTotal(
                        recurring, today, periodFinish = finish?.toLocalDate(),
                    ),
                    today = today,
                    periodFinish = finish?.toLocalDate() ?: today,
                )
                headline(money(safe.safeToday))
                progress(safe.safeToday, safe.dailyAllowance)
                line(context.getString(R.string.widget_allowance, money(safe.dailyAllowance)))
                line(context.getString(R.string.widget_today_spent, money(spent)))
                if (kind == WidgetKind.DASHBOARD) line(context.getString(R.string.widget_balance, money(budget - total)))
            } else {
                headline(money((daily - spent).max(BigDecimal.ZERO)))
                progress(daily - spent, daily)
                line(context.getString(R.string.widget_today_spent, money(spent)))
                line(context.getString(R.string.widget_balance, money(budget - total)))
            }
            if (kind == WidgetKind.DASHBOARD || kind == WidgetKind.EXTEND) {
                line(context.getString(if (rows.isEmpty()) R.string.widget_no_activity else R.string.widget_recent))
                rows.sortedByDescending { it.date }.take(4).forEach {
                    line("${date.format(it.date.toLocalDate())}   ${categoryKey(it).label(context)} · ${money(it.value)}")
                }
            }
        }
    }
    return json.put("lines", lines).put("routes", routes).toString()
}
