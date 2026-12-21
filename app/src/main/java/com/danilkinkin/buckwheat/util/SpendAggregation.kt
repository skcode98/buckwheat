package com.danilkinkin.buckwheat.util

import java.math.BigDecimal
import java.util.Locale

// A label + amount pair used by every grouped spending list (categories, tags, ...).
data class NamedAmount(
    val name: String,
    val amount: BigDecimal,
)

// Identity of a grouped label: case and surrounding whitespace never create a second row.
fun normalizeAggregateLabel(label: String): String = label.trim().lowercase(Locale.ROOT)

// Merges rows whose labels are equal up to case/whitespace (a custom category named like a
// built-in one, "Food" vs "food" tags) and returns one row per identity, largest first.
// Blank labels are dropped. Pure so it is unit-testable.
fun mergeNamedAmounts(items: List<NamedAmount>): List<NamedAmount> {
    val merged = linkedMapOf<String, NamedAmount>()
    items.forEach { item ->
        val label = item.name.trim()
        if (label.isEmpty()) return@forEach
        val identity = normalizeAggregateLabel(label)
        val existing = merged[identity]
        merged[identity] = if (existing == null) {
            NamedAmount(label, item.amount)
        } else {
            existing.copy(amount = existing.amount + item.amount)
        }
    }
    return merged.values.sortedByDescending { it.amount }
}
