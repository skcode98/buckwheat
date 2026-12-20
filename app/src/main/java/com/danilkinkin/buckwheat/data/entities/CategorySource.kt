package com.danilkinkin.buckwheat.data.entities

// Provenance of the persisted category on a transaction (F13). Merchant memory only
// learns from USER rows, so an AI guess or a keyword match can never become a de-facto
// locked merchant rule. A null source means unknown/legacy: rows written before this
// column existed are never treated as a user choice.
enum class CategorySource {
    // The user picked the category for this row (editor, bulk dialog, capture confirm).
    USER,

    // The deterministic on-device classifier (seed keywords, import heuristics).
    OFFLINE,

    // The AI model suggested the category.
    AI,

    // Merchant memory, a persisted merchant/keyword rule, or their backfill.
    LEARNED,

    // An automation rule (F9) set the category.
    RULE,
    ;

    companion object {
        // Tolerant on purpose: backups written by a newer build may carry a value this
        // build does not know, which reads as "unknown" instead of crashing the restore.
        fun fromStored(value: String?): CategorySource? {
            val trimmed = value?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            return entries.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
        }
    }
}
