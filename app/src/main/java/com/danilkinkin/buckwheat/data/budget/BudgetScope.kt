package com.danilkinkin.buckwheat.data.budget

import androidx.datastore.preferences.core.stringPreferencesKey
import java.time.LocalDate

// Scope metadata of the active budget period. The engine stays range-based: these keys
// only describe the plan (period preset, track/type, account filter) so an archived
// BudgetPeriod can keep that context. Empty account ids mean "all accounts".
val budgetPeriodTypeStoreKey = stringPreferencesKey("budgetPeriodType")
val budgetTrackTypeStoreKey = stringPreferencesKey("budgetTrackType")
val budgetTypeStoreKey = stringPreferencesKey("budgetType")
val budgetAccountIdsStoreKey = stringPreferencesKey("budgetAccountIds")

const val PERIOD_TYPE_DAILY = "DAILY"
const val PERIOD_TYPE_WEEKLY = "WEEKLY"
const val PERIOD_TYPE_MONTHLY = "MONTHLY"
const val PERIOD_TYPE_YEARLY = "YEARLY"
const val PERIOD_TYPE_CUSTOM = "CUSTOM"

const val TRACK_TYPE_ALL = "ALL"
const val TRACK_TYPE_ADDED_ONLY = "ADDED_ONLY"

const val BUDGET_TYPE_EXPENSE = "EXPENSE"
const val BUDGET_TYPE_SAVINGS = "SAVINGS"

// Track type and savings budget are persisted for forward compatibility only. Their
// behavior is deliberately deferred (F11 plan items 11-12): track type has no defined
// product meaning yet, and a savings budget needs a reliable goal marker on Transaction
// (goal allocations are currently plain SPENT rows). The constructor preserves whatever
// is stored; nothing branches on these values.

data class BudgetScope(
    val periodType: String = PERIOD_TYPE_CUSTOM,
    val trackType: String = TRACK_TYPE_ALL,
    val budgetType: String = BUDGET_TYPE_EXPENSE,
    val accountIds: String = "",
)

// Canonical CSV form: positive numeric ids only, deduplicated and sorted, so two
// equivalent selections always compare and persist identically.
fun normalizeAccountIds(raw: String): String =
    raw.split(',')
        .mapNotNull { it.trim().toLongOrNull() }
        .filter { it > 0 }
        .distinct()
        .sorted()
        .joinToString(",")

fun parseAccountIds(raw: String?): Set<Long> =
    raw.orEmpty().split(',')
        .mapNotNull { it.trim().toLongOrNull() }
        .filter { it > 0 }
        .toSet()

// Empty scope = every account. Rows without an account (legacy data) belong to the
// default account; when that is unknown they are kept rather than silently dropped.
fun isAccountInBudgetScope(
    accountId: Long?,
    scope: Set<Long>,
    defaultAccountId: Long? = null,
): Boolean {
    if (scope.isEmpty()) return true
    val effectiveAccountId = accountId ?: defaultAccountId ?: return true
    return effectiveAccountId in scope
}

// Finish date prefill for the period-preset chips, relative to the chosen start.
// Null for CUSTOM (leave the user's dates alone).
fun presetFinishDate(periodType: String, start: LocalDate): LocalDate? = when (periodType) {
    PERIOD_TYPE_DAILY -> start
    PERIOD_TYPE_WEEKLY -> start.plusDays(6)
    PERIOD_TYPE_MONTHLY -> start.plusMonths(1).minusDays(1)
    PERIOD_TYPE_YEARLY -> start.plusYears(1).minusDays(1)
    else -> null
}
