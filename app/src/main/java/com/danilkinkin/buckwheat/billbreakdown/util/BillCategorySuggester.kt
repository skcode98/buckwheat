package com.danilkinkin.buckwheat.billbreakdown.util

import com.danilkinkin.buckwheat.data.categories.offlineCategoryOrNull

// Pure category suggestion for extracted items, in priority order:
// exact custom-category match, contains match, offline keyword classifier,
// then the parent expense category as a fallback.
fun suggestCategory(
    itemName: String,
    customCategories: List<String>,
    parentCategory: String?,
): String? {
    val name = itemName.trim()
    if (name.isNotBlank()) {
        customCategories.firstOrNull { it.equals(name, ignoreCase = true) }?.let { return it }
        val lower = name.lowercase()
        customCategories.firstOrNull {
            val candidate = it.lowercase()
            candidate.isNotBlank() && (lower.contains(candidate) || candidate.contains(lower))
        }?.let { return it }
        offlineCategoryOrNull(name)?.let { return it.name }
    }
    return parentCategory?.takeIf { it.isNotBlank() }
}
