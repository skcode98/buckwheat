package com.danilkinkin.buckwheat.data.budget

import androidx.datastore.preferences.core.stringPreferencesKey

// Currency the active budget was saved in (ISO code or custom currency text).
// Absent on legacy installs, which are never treated as paused.
val budgetCurrencyStoreKey = stringPreferencesKey("budgetCurrency")

// A budget is paused only when it was explicitly saved in a currency that no
// longer matches the current one. Amounts are never converted automatically;
// the user re-applies the budget explicitly.
fun isBudgetPaused(budgetCurrency: String?, currentCurrency: String?): Boolean =
    !budgetCurrency.isNullOrBlank() && budgetCurrency != currentCurrency.orEmpty()
