package com.danilkinkin.buckwheat.data.budget

import androidx.datastore.preferences.core.stringPreferencesKey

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
