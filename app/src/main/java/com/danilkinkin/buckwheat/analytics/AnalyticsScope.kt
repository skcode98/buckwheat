package com.danilkinkin.buckwheat.analytics

import com.danilkinkin.buckwheat.data.budget.BudgetScope
import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType

internal fun analyticsRows(
    rows: List<Transaction>,
    ids: Set<Long>,
    defaultId: Long?,
): List<Transaction> = if (ids.isEmpty()) rows else rows.filter {
    it.isBudgetMarker || it.type == TransactionType.SET_DAILY_BUDGET ||
        isAccountInBudgetScope(it.accountId, ids, defaultId)
}

internal fun comparablePeriods(
    periods: List<BudgetPeriod>,
    scope: BudgetScope,
    currency: String,
): List<BudgetPeriod> {
    val ids = parseAccountIds(scope.accountIds)
    return periods.filter {
        !it.paused && !it.isImported && it.currencyCode == currency &&
            parseAccountIds(it.accountIds) == ids && it.trackType == scope.trackType &&
            it.budgetType == scope.budgetType
    }
}
