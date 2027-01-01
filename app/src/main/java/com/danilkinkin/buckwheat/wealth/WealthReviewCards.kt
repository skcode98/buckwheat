package com.danilkinkin.buckwheat.wealth

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import java.text.NumberFormat

@Composable
internal fun ReviewCards(
    review: MonthlyReview,
    groups: Array<String>,
    open: (Page) -> Unit,
    manage: (Group) -> Unit
) {
    Panel(stringResource(R.string.wealth_cash_flow)) {
        Figure(R.string.wealth_cash_change, review.cashFlow)
        val amounts = listOf(
            R.string.wealth_received to review.totals.income,
            R.string.wealth_living to review.expenses,
            R.string.wealth_premiums to review.premiums,
            R.string.wealth_emi to review.installments,
            R.string.wealth_invested_month to review.contributions,
            R.string.wealth_retained to (review.totals.saved - review.contributions)
        )
        val scale = amounts.maxOf { it.second }
        amounts.forEach { (label, value) ->
            if (value > 0) {
                Figure(label, value)
                Meter(value, scale)
            }
        }
        HorizontalDivider()
        Figure(R.string.wealth_left, review.totals.left)
        HelpNote(R.string.wealth_cash_help)
        TextButton({ open(Page.BUDGET) }) { Text(stringResource(R.string.wealth_budget)) }
    }
    Panel(stringResource(R.string.wealth_check)) {
        Figure(R.string.wealth_missing_income, review.unreceived)
        Figure(R.string.wealth_unpaid, review.outstanding)
        if (review.unreceived > 0) TextButton({ manage(Group.INCOME) }) {
            Text(stringResource(R.string.wealth_manage, groups[Group.INCOME.ordinal]))
        }
        if (review.outstanding > 0) OutlinedButton({ open(Page.DUES) }) {
            Text(stringResource(R.string.wealth_payments))
        }
    }
    Panel(stringResource(R.string.wealth_reconcile)) {
        if (review.expectedCash == null) Text(stringResource(R.string.wealth_match_needed))
        else {
            Figure(R.string.wealth_open_cash, review.openingCash)
            Figure(R.string.wealth_linked_change, review.linkedChange)
            Figure(R.string.wealth_expected_cash, review.expectedCash)
            Figure(R.string.wealth_recorded_cash, review.closingCash)
            Figure(R.string.wealth_gap, review.closingCash - review.expectedCash)
            Text(stringResource(R.string.wealth_linked_help), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(if (review.difference == 0L) R.string.wealth_balanced else R.string.wealth_gap_help))
        }
        OutlinedButton({ manage(Group.ACCOUNT) }) {
            Text(stringResource(R.string.wealth_manage, groups[Group.ACCOUNT.ordinal]))
        }
    }
    Panel(stringResource(R.string.wealth_worth)) {
        Figure(R.string.wealth_worth, review.totals.worth)
        review.worthChange?.let { Figure(R.string.wealth_delta, it) }
        HelpNote(R.string.wealth_note)
        TextButton({ open(Page.PORTFOLIO) }) { Text(stringResource(R.string.wealth_portfolio)) }
    }
}

@Composable
internal fun DebtReview(review: MonthlyReview, manage: (Entry?) -> Unit) {
    DebtTimeline(review.loans)
    Panel(stringResource(R.string.wealth_debt)) {
        if (review.loans.isEmpty()) Hint(R.string.wealth_no_data)
        Figure(R.string.wealth_outstanding, review.debt)
        Figure(R.string.wealth_emi, review.installments)
        Figure(R.string.wealth_emi_left, review.emiLeft)
        val income = review.totals.income
        if (income > 0) {
            val ratio = NumberFormat.getPercentInstance().format(review.installments.toDouble() / income)
            Text(stringResource(R.string.wealth_emi_ratio, ratio))
            Meter(review.installments, income)
        }
        HelpNote(R.string.wealth_debt_note)
        OutlinedButton({ manage(null) }) { Text(stringResource(R.string.wealth_manage_debt)) }
    }
    review.loans.forEach { loan ->
        Panel(listOf(loan.name, loan.owner).filter { it.isNotBlank() }.joinToString(" · ")) {
            Figure(R.string.wealth_outstanding, loan.balance)
            if (loan.basis > 0) {
                Figure(R.string.wealth_principal, loan.basis)
                Meter(loan.basis - loan.balance, loan.basis)
            }
            Figure(R.string.wealth_emi, loan.actual)
            Figure(R.string.wealth_emi_left, loan.unpaid)
            if (loan.unpaid > 0) loan.due?.let { Text(stringResource(R.string.wealth_due_label, it.toString())) }
            if (loan.months > 0) Text(stringResource(R.string.wealth_term, loan.months))
            if (loan.balance > 0L && loan.months > 0) {
                PrepaymentPanel(loan.name, loan.balance, loan.basis, loan.actual, loan.due, loan.months, manage)
            }
            TextButton({ manage(loan) }) { Text(stringResource(R.string.wealth_manage, loan.name)) }
        }
    }
}

@Composable
internal fun CarryForward(options: List<Entry>, groups: Array<String>, busy: Boolean, copy: (Set<Long>) -> Unit) {
    if (options.isEmpty()) {
        Hint(R.string.wealth_nothing_copy)
        return
    }
    var selection by rememberSaveable { mutableStateOf(longArrayOf()) }
    val selected = options.filter { it.id in selection }
    Panel(stringResource(R.string.wealth_copy)) {
        Text(stringResource(R.string.wealth_copy_info))
        val recurring = options.filter { row ->
            row.group == Group.ACCOUNT || (row.plan > 0 && row.day > 0 &&
                row.end?.isBefore(row.month.plusMonths(1).atDay(1)) != true &&
                (row.group != Group.LOAN || row.balance > 0))
        }
        if (recurring.isNotEmpty()) OutlinedButton({ selection = recurring.map { it.id }.toLongArray() }) {
            Text(stringResource(R.string.wealth_recurring))
        }
        Figure(R.string.wealth_plan_balance, Totals(selected).plannedLeft)
        TextButton({
            selection = if (selected.size == options.size) longArrayOf() else options.map { it.id }.toLongArray()
        }) {
            Text(stringResource(if (selected.size == options.size) R.string.wealth_clear else R.string.wealth_select))
        }
    }
    options.groupBy { it.group }.forEach { (group, entries) ->
        Panel(groups[group.ordinal]) {
            entries.forEach { entry ->
                val checked = entry.id in selection
                val value = if (group == Group.ACCOUNT || group == Group.GOAL) entry.balance else entry.plan
                val label = listOf(entry.name, entry.owner, money(value), entry.end?.toString().orEmpty())
                    .filter { it.isNotBlank() }.joinToString(" · ")
                FilterChip(checked, {
                    selection = if (checked) selection.filterNot { it == entry.id }.toLongArray()
                        else selection + entry.id
                }, label = { Text(label) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp))
            }
        }
    }
    Button({ copy(selected.map { it.id }.toSet()) }, Modifier.fillMaxWidth(), enabled = selected.isNotEmpty() && !busy) {
        Text(stringResource(R.string.wealth_copy_count, selected.size))
    }
}
