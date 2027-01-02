package com.danilkinkin.buckwheat.wealth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.wealth.networth.NetWorthPanel
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.abs

internal fun Page.reportTitle() = when (this) {
    Page.STORY -> R.string.wealth_story
    Page.PAYDAY -> R.string.wealth_payday
    Page.SETUP -> R.string.wealth_setup
    Page.HISTORY -> R.string.wealth_history
    Page.YEAR -> R.string.wealth_year
    Page.REVIEW -> R.string.wealth_review
    Page.CARRY -> R.string.wealth_copy
    Page.DEBT -> R.string.wealth_debt
    Page.BUDGET -> R.string.wealth_budget
    Page.PORTFOLIO -> R.string.wealth_portfolio
    Page.DUES -> R.string.wealth_payments
    Page.TARGETS -> R.string.wealth_targets
    Page.TRENDS -> R.string.wealth_trends
    Page.SEARCH -> R.string.wealth_search
    Page.TOOLS -> R.string.wealth_tools
    Page.HEALTH -> R.string.wealth_financial_health
    Page.XIRR -> R.string.wealth_xirr_title
    else -> R.string.wealth_title
}

@Composable
internal fun Overview(rows: List<Entry>, groups: Array<String>, closed: Boolean, open: (Page) -> Unit,
    manage: (Group) -> Unit, edit: (Entry) -> Unit) {
    if (closed) Hint(R.string.wealth_closed)
    if (rows.isEmpty() && !closed) {
        Panel(stringResource(R.string.wealth_start)) {
            WalletArt()
            Text(stringResource(R.string.wealth_fresh))
            Button({ open(Page.SETUP) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.wealth_setup)) }
            TextButton({ open(Page.HISTORY) }) { Text(stringResource(R.string.wealth_history)) }
        }
        return
    }
    val totals = Totals(rows)
    Panel(stringResource(R.string.wealth_flow)) {
        Figure(R.string.wealth_received, totals.income)
        val spent = totals.income - totals.left - totals.saved
        val scale = maxOf(totals.income, spent + totals.saved)
        Meter(totals.income, scale)
        Figure(R.string.wealth_spent_short, spent)
        Meter(spent, scale)
        Figure(R.string.wealth_rate, totals.saved)
        Meter(totals.saved, scale)
        if (totals.saved > totals.income && totals.rate != null) {
            Text(stringResource(R.string.wealth_saving_rate, java.text.NumberFormat.getPercentInstance().format(totals.rate / 100)))
        }
        TextButton({ open(Page.BUDGET) }) { Text(stringResource(R.string.wealth_budget)) }
    }
    NetWorthPanel()
    val accounts = rows.filter { it.group == Group.ACCOUNT }
    TextRow(Modifier.clickable { manage(Group.ACCOUNT) }, icon = painterResource(R.drawable.ic_payment_bank),
        text = groups[Group.ACCOUNT.ordinal], endIcon = painterResource(R.drawable.ic_arrow_right),
        description = if (accounts.isEmpty()) stringResource(R.string.wealth_connect) else money(accounts.sumOf { it.balance }))
    val recent = rows.asReversed().filter { it.group != Group.ACCOUNT }.take(4)
    if (recent.isNotEmpty()) {
        Panel(stringResource(R.string.wealth_recent)) {
            recent.forEach { row ->
                TextRow(Modifier.clickable { edit(row) }, iconInset = false, text = row.name,
                    description = groups[row.group.ordinal],
                    endCaption = money(if (row.group == Group.GOAL) row.balance else row.actual))
            }
        }
    }
}

@Composable
internal fun PlanningMenu(insights: Boolean, open: (Page) -> Unit) {
    val pages = if (insights) listOf(Page.REVIEW to R.drawable.ic_bill_analytics,
        Page.PORTFOLIO to R.drawable.ic_payment_bank, Page.TRENDS to R.drawable.ic_analytics,
        Page.YEAR to R.drawable.ic_calendar, Page.HISTORY to R.drawable.ic_autorenew,
        Page.STORY to R.drawable.ic_star)
    else listOf(Page.DUES to R.drawable.ic_clock, Page.PAYDAY to R.drawable.ic_autorenew, Page.BUDGET to R.drawable.ic_balance_wallet,
        Page.TARGETS to R.drawable.ic_star, Page.DEBT to R.drawable.ic_payment_card,
        Page.TOOLS to R.drawable.ic_equalizer, Page.HEALTH to R.drawable.ic_analytics,
        Page.XIRR to R.drawable.ic_bill_analytics)
    ActionGrid(pages.map { it.first.reportTitle() to it.second }) { open(pages[it].first) }
}

@Composable
internal fun HelpNote(note: Int) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton({ expanded = !expanded }) {
        Text(stringResource(if (expanded) R.string.wealth_hide else R.string.wealth_how))
    }
    if (expanded) Text(stringResource(note), style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        shape = featureCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
internal fun Figure(label: Int, amount: Long) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(label), Modifier.weight(1f))
        Text(money(amount), style = MaterialTheme.typography.titleMedium,
            color = if (amount < 0) MaterialTheme.colorScheme.error else LocalContentColor.current)
    }
}

@Composable
internal fun Meter(value: Long, total: Long) {
    if (total > 0) LinearProgressIndicator(
        progress = { (value.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun Budget(rows: List<Entry>, groups: Array<String>, open: (Group) -> Unit) {
    val report = PlanReport(rows)
    Panel(stringResource(R.string.wealth_forecast)) {
        Figure(R.string.wealth_left, Totals(rows).left)
        Figure(R.string.wealth_remaining, report.pending)
        Figure(R.string.wealth_after, report.afterPlans)
        Figure(R.string.wealth_over, report.overBudget)
        HelpNote(R.string.wealth_forecast_note)
    }
    Group.entries.filter { it.allocation }.forEach { group ->
        val items = report.allocations.filter { it.group == group }
        val actual = items.sumOf { it.actual }
        val plan = items.sumOf { it.plan }
        Panel(groups[group.ordinal]) {
            Text(stringResource(R.string.wealth_pair, money(actual), money(plan)))
            Meter(actual, plan)
            items.filter { it.actual != it.plan }.forEach {
                Text(stringResource(if (it.actual > it.plan) R.string.wealth_above else R.string.wealth_below,
                    it.name, money(abs(it.actual - it.plan))))
            }
            TextButton({ open(group) }) { Text(stringResource(R.string.wealth_manage, groups[group.ordinal])) }
        }
    }
}

@Composable
internal fun Portfolio(rows: List<Entry>, groups: Array<String>, open: (Group) -> Unit) {
    val holdings = rows.filter { it.group == Group.INVEST }
    val accounts = rows.filter { it.group == Group.ACCOUNT }
    val loans = rows.filter { it.group == Group.LOAN }
    val invested = holdings.sumOf { it.balance }
    val assets = invested + accounts.sumOf { it.balance }
    val known = holdings.filter { it.basis > 0 }
    InvestmentMix(holdings)
    Panel(stringResource(R.string.wealth_worth)) {
        BalanceText(Totals(rows).worth, large = true)
        Figure(R.string.wealth_assets, assets)
        Figure(R.string.wealth_outstanding, loans.sumOf { it.balance })
        if (holdings.none { it.balance > 0 } || holdings.any { it.balance < 0 }) {
            Figure(R.string.wealth_value, invested)
        }
        if (known.isNotEmpty()) Figure(R.string.wealth_known_gain, known.sumOf { it.balance - it.basis })
        HelpNote(R.string.wealth_note)
    }
    for (group in listOf(Group.ACCOUNT, Group.INVEST, Group.LOAN, Group.INSURANCE)) {
        Panel(groups[group.ordinal]) {
            val items = rows.filter { it.group == group }.sortedByDescending { it.balance }
            if (items.isEmpty()) Hint(R.string.wealth_no_data)
            items.forEach { item ->
                Text(listOf(item.name, item.owner, money(item.balance)).filter { it.isNotBlank() }.joinToString(" · "))
                when (group) {
                    Group.ACCOUNT -> Meter(item.balance, assets)
                    Group.LOAN -> {
                        Meter(item.basis - item.balance, item.basis)
                        Figure(R.string.wealth_emi, item.actual)
                        if (item.months > 0) Text(stringResource(R.string.wealth_term, item.months))
                    }
                    Group.INSURANCE -> item.end?.let { Text(stringResource(R.string.wealth_end_label, it.toString())) }
                    else -> Unit
                }
            }
            TextButton({ open(group) }) { Text(stringResource(R.string.wealth_manage, groups[group.ordinal])) }
        }
    }
}

@Composable
internal fun Payments(rows: List<Entry>, locked: Boolean, mark: (Entry) -> Unit) {
    val due = obligations(rows)
    val today = LocalDate.now()
    Panel(stringResource(R.string.wealth_pending, money(due.sumOf { it.unpaid }))) {
        Text(stringResource(R.string.wealth_payment_note))
        if (due.isEmpty()) Hint(R.string.wealth_none_due)
    }
    due.forEach { item ->
        val dueDate = item.due
        Panel(listOf(item.name, item.owner).filter { it.isNotBlank() }.joinToString(" · ")) {
            if (dueDate != null) {
                Text(
                    stringResource(
                        if (dueDate.isBefore(today)) R.string.wealth_overdue else R.string.wealth_due_label,
                        dueDate.toString(),
                    )
                )
            }
            Figure(R.string.wealth_remaining, item.unpaid)
            Meter(item.actual, item.plan)
            OutlinedButton({ mark(item) }, enabled = !locked) { Text(stringResource(R.string.wealth_mark)) }
        }
    }
    val settled = rows.filter { it.group.allocation && it.day > 0 && it.plan > 0 && it.actual >= it.plan }
    if (settled.isNotEmpty()) {
        Panel(stringResource(R.string.wealth_done)) {
            settled.forEach {
                TextRow(iconInset = false, text = it.name, description = stringResource(R.string.wealth_settled, money(it.actual)))
            }
        }
    }
}

@Composable
internal fun Targets(rows: List<Entry>, manage: () -> Unit) {
    val goals = rows.filter { it.group == Group.GOAL }.sortedBy { it.end ?: LocalDate.MAX }
    Panel(stringResource(R.string.wealth_targets)) {
        if (goals.isEmpty()) Hint(R.string.wealth_no_data)
        Figure(R.string.wealth_target, goals.sumOf { it.basis })
        Figure(R.string.wealth_needed, goals.sumOf { (it.basis - it.balance).coerceAtLeast(0L) })
        val targets = goals.mapNotNull { it.monthlyTarget() }
        if (targets.size != goals.size) Text(stringResource(R.string.wealth_goal_missing))
        else if (targets.isNotEmpty()) Figure(R.string.wealth_monthly_needed, targets.sum())
        HelpNote(R.string.wealth_goal_note)
        Button(manage) { Text(stringResource(R.string.wealth_manage_goals)) }
    }
    goals.forEach { item ->
        Panel(item.name) {
            GoalArt(item.name)
            Figure(R.string.wealth_progress, item.balance)
            Figure(R.string.wealth_target, item.basis)
            Meter(item.balance, item.basis)
            item.end?.let { Text(stringResource(R.string.wealth_end_label, it.toString())) }
            when (val amount = item.monthlyTarget()) {
                null -> Text(stringResource(R.string.wealth_goal_missing))
                0L -> Text(stringResource(R.string.wealth_achieved))
                else -> Figure(R.string.wealth_monthly_needed, amount)
            }
        }
    }
}

@Composable
private fun Choices(labels: List<String>, selected: Int, select: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            FilterChip(index == selected, { select(index) }, label = { Text(label) })
        }
    }
}

@Composable
internal fun Trends(records: List<Entry>, month: YearMonth, open: (YearMonth) -> Unit) {
    var metric by rememberSaveable { mutableIntStateOf(0) }
    val labels = stringArrayResource(R.array.wealth_metrics)
    Choices(labels.toList(), metric) { metric = it }
    val history = records.groupBy { it.month }
    val points = (0L..11L).map { offset ->
        val period = month.minusMonths(offset)
        period to history[period]?.let { items ->
            val totals = Totals(items)
            when (metric) {
                0 -> totals.worth.takeIf { items.any { it.group in listOf(Group.ACCOUNT, Group.INVEST, Group.LOAN) } }
                1 -> totals.income
                2 -> items.filter { it.group == Group.HOME || it.group == Group.PERSONAL }.sumOf { it.actual }
                3 -> totals.saved
                4 -> totals.left
                else -> items.filter { it.group == Group.LOAN }.sumOf { it.balance }
            }
        }
    }
    val formatter = DateTimeFormatter.ofPattern("MMM yyyy")
    Panel(labels[metric]) {
        val current = points.first().second
        val previous = points[1].second
        if (current != null && previous != null) Figure(R.string.wealth_delta, current - previous)
        if (points.any { it.second != null }) MonthBars(points, line = metric == 0)
        else Hint(R.string.wealth_no_data)
        points.forEach { (date, value) ->
            Column(Modifier.fillMaxWidth().clickable { open(date) }.heightIn(min = 48.dp)) {
                Row {
                    Text(date.format(formatter), Modifier.weight(1f))
                    Text(value?.let(::money) ?: stringResource(R.string.wealth_no_data),
                        color = when {
                            value == null -> MaterialTheme.colorScheme.onSurfaceVariant
                            value < 0 -> MaterialTheme.colorScheme.error
                            else -> LocalContentColor.current
                        })
                }
            }
        }
    }
}

@Composable
internal fun FindEntry(records: List<Entry>, groups: Array<String>, owner: String, open: (Entry) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableIntStateOf(0) }
    var limit by rememberSaveable(query, category) { mutableIntStateOf(30) }
    Panel(stringResource(R.string.wealth_search)) {
        if (owner.isNotBlank()) Text(owner, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.wealth_query)) })
        Choices(listOf(stringResource(R.string.wealth_any)) + groups, category) { category = it }
    }
    val found = records.asReversed().filter {
        (category == 0 || it.group.ordinal == category - 1) &&
            "${it.name} ${it.owner} ${it.month} ${groups[it.group.ordinal]}".contains(query.trim(), ignoreCase = true)
    }
    Panel(stringResource(R.string.wealth_history)) {
        if (found.isEmpty()) Hint(R.string.wealth_no_match)
        found.take(limit).forEach { row ->
            val value = if (row.group == Group.ACCOUNT || row.group == Group.GOAL) row.balance else row.actual
            TextRow(Modifier.clickable { open(row) }, iconInset = false, text = row.name,
                description = listOf(row.month.toString(), groups[row.group.ordinal], row.owner, money(value))
                    .filter { it.isNotEmpty() }.joinToString(" · "))
        }
        if (found.size > limit) TextButton({ limit += 30 }) { Text(stringResource(R.string.wealth_more)) }
    }
}

@Composable
internal fun Calculators() {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var amount by rememberSaveable { mutableLongStateOf(0L) }
    var rate by rememberSaveable { mutableStateOf("") }
    var term by rememberSaveable { mutableStateOf("") }
    var pad by rememberSaveable { mutableStateOf(false) }
    Panel(stringResource(R.string.wealth_tools)) {
        Choices(stringArrayResource(R.array.wealth_calculators).toList(), mode) { mode = it }
        val label = when (mode) {
            0 -> R.string.wealth_contribution
            1 -> R.string.wealth_deposit
            else -> R.string.wealth_principal
        }
        OutlinedButton({ pad = true }, Modifier.fillMaxWidth()) { Text(stringResource(label) + ": " + money(amount)) }
        if (pad) AmountPad(label, amount, { pad = false }) { amount = it; pad = false }
        OutlinedTextField(rate, { rate = it.take(6) }, Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            label = { Text(stringResource(R.string.wealth_interest)) })
        OutlinedTextField(term, { term = it.take(3) }, Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            label = { Text(stringResource(R.string.wealth_duration)) })
    }
    val months = term.toIntOrNull() ?: 0
    val result = project(amount, paise(rate.replace(',', '.')) ?: -1L, months)
    Panel(stringResource(R.string.wealth_estimate)) {
        if (result == null) Text(stringResource(R.string.wealth_projection_help))
        else if (mode == 2) {
            Figure(R.string.wealth_installment, result.emi)
            Figure(R.string.wealth_repayment, result.repayment)
            Figure(R.string.wealth_interest_cost, result.repayment - amount)
        } else {
            val paid = if (mode == 0) amount * months else amount
            val end = if (mode == 0) result.sip else result.deposit
            Figure(R.string.wealth_future, end)
            Figure(R.string.wealth_basis, paid)
            Figure(R.string.wealth_growth, end - paid)
        }
        HelpNote(R.string.wealth_assumptions)
    }
}

@Composable
internal fun HealthReport(rows: List<Entry>, groups: Array<String>) {
    val health = FinancialHealth(rows)
    Panel(stringResource(R.string.wealth_financial_health)) {
        @Composable
        fun Metric(label: Int, value: String, tone: androidx.compose.ui.graphics.Color = LocalContentColor.current) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(label), Modifier.weight(1f))
                Text(value, style = MaterialTheme.typography.titleMedium, color = tone)
            }
        }

        health.score?.let {
            val tone = when {
                it >= 70 -> MaterialTheme.colorScheme.primary
                it >= 40 -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.error
            }
            Metric(R.string.wealth_score, "${it}/100", tone)
            LinearProgressIndicator(progress = { (it / 100f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        }
        health.cover?.let { Metric(R.string.wealth_cover, stringResource(R.string.wealth_cover_months, String.format("%.1f", it))) }
        health.dti?.let {
            val tone = if (it <= 30.0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            Metric(R.string.wealth_dti, String.format("%.1f%%", it), tone)
        }
        health.savingsRate?.let {
            val tone = if (it >= 20.0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            Metric(R.string.wealth_savings_rate, String.format("%.1f%%", it), tone)
        }

        if (health.cover == null && health.dti == null && health.score == null && health.savingsRate == null) {
            Hint(R.string.wealth_no_data)
        } else {
            val tips = buildList {
                if (health.cover != null && health.cover < 3.0) add(stringResource(R.string.wealth_health_tip_cover))
                if (health.dti != null && health.dti > 30.0) add(stringResource(R.string.wealth_health_tip_dti))
                if (health.savingsRate != null && health.savingsRate < 20.0) add(stringResource(R.string.wealth_health_tip_savings))
                if (isEmpty()) add(stringResource(R.string.wealth_health_tip_good))
            }
            tips.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
internal fun XirrScreen() {
    var amount by rememberSaveable { mutableLongStateOf(0L) }
    var pad by rememberSaveable { mutableStateOf(false) }
    var valuationDate by rememberSaveable { mutableStateOf(java.time.LocalDate.now().toString()) }
    var contribDate by rememberSaveable { mutableStateOf(java.time.LocalDate.now().minusMonths(1).toString()) }
    var contribAmount by rememberSaveable { mutableLongStateOf(0L) }
    var contribPad by rememberSaveable { mutableStateOf(false) }
    var contributions by rememberSaveable { mutableStateOf(listOf<Pair<String, Long>>()) }
    var result by rememberSaveable { mutableStateOf<Double?>(null) }
    var error by rememberSaveable { mutableStateOf(false) }

    Panel(stringResource(R.string.wealth_xirr_title)) {
        OutlinedButton({ pad = true }, Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.wealth_value) + ": " + money(amount))
        }
        if (pad) AmountPad(R.string.wealth_value, amount, { pad = false }) { amount = it; pad = false }
        OutlinedTextField(valuationDate, { valuationDate = it.take(10) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.wealth_xirr_valuation_date)) })
        OutlinedTextField(contribDate, { contribDate = it.take(10) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.wealth_xirr_date_format)) })
        OutlinedButton({ contribPad = true }, Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.wealth_xirr_contribution) + ": " + money(contribAmount))
        }
        if (contribPad) AmountPad(R.string.wealth_xirr_contribution, contribAmount, { contribPad = false }) { contribAmount = it; contribPad = false }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({
                val d = runCatching { java.time.LocalDate.parse(contribDate) }.getOrNull()
                if (d != null && contribAmount > 0L) {
                    contributions = contributions + (contribDate to contribAmount)
                    contribAmount = 0L
                    error = false
                } else error = true
            }) { Text(stringResource(R.string.wealth_xirr_add)) }
        }
        contributions.forEachIndexed { index, (d, a) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(d + " · " + money(a), style = MaterialTheme.typography.bodyMedium)
                TextButton({ contributions = contributions.toMutableList().also { it.removeAt(index) } }) {
                    Text(stringResource(R.string.wealth_xirr_remove))
                }
            }
        }
        Button({
            val vd = runCatching { java.time.LocalDate.parse(valuationDate) }.getOrNull()
            val parsed = contributions.mapNotNull { (ds, am) ->
                runCatching { java.time.LocalDate.parse(ds) }.getOrNull()?.let { it to am }
            }
            result = if (vd != null) xirr(parsed, vd, amount) else null
            error = result == null
        }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.wealth_done)) }
        when {
            result != null -> Text(stringResource(R.string.wealth_xirr_percent).replace("{0}", String.format("%.2f", result)))
            error -> Text(stringResource(R.string.wealth_xirr_invalid_help))
        }
    }
}

@Composable
internal fun PrepaymentPanel(name: String, balance: Long, basis: Long, actual: Long, due: java.time.LocalDate?, months: Int, manage: (Entry?) -> Unit) {
    var rate by rememberSaveable { mutableStateOf("") }
    var extra by rememberSaveable { mutableLongStateOf(0L) }
    var pad by rememberSaveable { mutableStateOf(false) }
    var result by rememberSaveable { mutableStateOf<Prepayment?>(null) }
    var error by rememberSaveable { mutableStateOf(false) }
    val rateBps = paise(rate.replace(',', '.')) ?: -1L
    Panel(stringResource(R.string.wealth_loan_prepayment_calculate)) {
        OutlinedTextField(rate, { rate = it.take(6) }, Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            label = { Text(stringResource(R.string.wealth_loan_prepayment_rate)) })
        OutlinedButton({ pad = true }, Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.wealth_loan_prepayment_extra) + ": " + money(extra))
        }
        if (pad) AmountPad(R.string.wealth_loan_prepayment_extra, extra, { pad = false }) { extra = it; pad = false }
        Button({
            val r = prepay(balance, rateBps, months, extra)
            result = r
            error = r == null
        }, enabled = balance > 0L && months > 0) {
            Text(stringResource(R.string.wealth_loan_prepayment_calculate))
        }
        result?.let {
            Figure(R.string.wealth_loan_prepayment_months_saved, (months - it.months).toLong())
            Figure(R.string.wealth_loan_prepayment_interest_saved, it.saved)
            Text(stringResource(R.string.wealth_loan_prepayment_emi_unchanged))
        }
        if (error) Text(stringResource(R.string.wealth_loan_prepayment_invalid))
    }
}
