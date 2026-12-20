package com.danilkinkin.buckwheat.data.categories

import com.danilkinkin.buckwheat.data.entities.CategoryKeywordKind
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.MerchantRuleSource

// Pure, DB-free view of one persisted merchant rule. The Room entity and the backup rows
// map into this so precedence can be unit-tested without Android.
data class MerchantRuleCandidate(
    val pattern: String,
    val category: String,
    val lockedByUser: Boolean = false,
    val source: MerchantRuleSource = MerchantRuleSource.USER,
)

// Pure view of one ordered keyword rule (see CategoryKeywordRule).
data class KeywordRuleCandidate(
    val category: String,
    val keyword: String,
    val kind: CategoryKeywordKind = CategoryKeywordKind.INCLUDE,
    val position: Int = 0,
)

// A category that inherits a built-in SpendCategory keyword list (seed_name). The display
// name may differ after a rename, which is exactly what keeps seed keywords working.
data class SeedKeywordCategory(
    val name: String,
    val keywords: List<String>,
)

// A resolved category plus who produced it, so the caller can persist provenance
// (F13) instead of guessing from the category string.
data class CategoryResolution(
    val category: String,
    val source: CategorySource,
)

// Resolution precedence for a spend's category (F10), highest first:
//   1. locked user merchant rule
//   2. unlocked (AI/auto/import) merchant rule
//   3. ordered keyword rules (include/exclude, first matching group wins)
//   4. built-in seed keywords (through seed_name after a rename)
// Persisted transaction categories still win for display; the caller only resolves rows
// that have no category yet.
object MerchantRuleResolver {

    // A one-character "merchant" is usually a parser artifact; learning from it would
    // over-match almost everything.
    const val MIN_MERCHANT_PATTERN_LENGTH = 2

    fun bestMerchantRule(
        pattern: String,
        rules: List<MerchantRuleCandidate>,
    ): MerchantRuleCandidate? =
        rules
            .filter { it.pattern == pattern && it.category.isNotBlank() }
            .minWithOrNull(
                compareByDescending<MerchantRuleCandidate> { it.lockedByUser }
                    .thenBy { sourceRank(it.source) }
                    .thenBy { it.category },
            )

    // A user rule always outranks everything; within unlocked rules USER beats AI beats
    // AUTO beats IMPORT (a user-confirmed import beats a model guess).
    private fun sourceRank(source: MerchantRuleSource): Int = when (source) {
        MerchantRuleSource.USER -> 0
        MerchantRuleSource.AI -> 1
        MerchantRuleSource.AUTO -> 2
        MerchantRuleSource.IMPORT -> 3
    }

    fun resolve(
        comment: String,
        merchantRules: List<MerchantRuleCandidate>,
        keywordRules: List<KeywordRuleCandidate> = emptyList(),
        seedCategories: List<SeedKeywordCategory> = emptyList(),
    ): String? = resolveWithSource(comment, merchantRules, keywordRules, seedCategories)?.category

    // Same precedence, but keeps which stage matched: persisted rules and keyword rules
    // are LEARNED, while the built-in seed classifier is OFFLINE.
    fun resolveWithSource(
        comment: String,
        merchantRules: List<MerchantRuleCandidate>,
        keywordRules: List<KeywordRuleCandidate> = emptyList(),
        seedCategories: List<SeedKeywordCategory> = emptyList(),
    ): CategoryResolution? {
        val pattern = MerchantCategoryMemory.normalizeMerchant(comment)
        if (pattern.isNotBlank()) {
            bestMerchantRule(pattern, merchantRules)?.let {
                return CategoryResolution(it.category, CategorySource.LEARNED)
            }
        }
        matchOrderedKeywords(comment, keywordGroups(keywordRules))?.let {
            return CategoryResolution(it, CategorySource.LEARNED)
        }
        matchOrderedKeywords(comment, seedGroups(seedCategories))?.let {
            return CategoryResolution(it, CategorySource.OFFLINE)
        }
        return null
    }

    // Group keyword rules by category, ordered by each group's minimum position.
    fun keywordGroups(rules: List<KeywordRuleCandidate>): List<KeywordGroup> =
        rules
            .filter { it.keyword.isNotBlank() }
            .groupBy { it.category }
            .map { (category, rows) ->
                KeywordGroup(
                    category = category,
                    includes = rows
                        .filter { it.kind == CategoryKeywordKind.INCLUDE }
                        .sortedBy { it.position }
                        .map { it.keyword.trim().lowercase() }
                        .distinct(),
                    excludes = rows
                        .filter { it.kind == CategoryKeywordKind.EXCLUDE }
                        .sortedBy { it.position }
                        .map { it.keyword.trim().lowercase() }
                        .distinct(),
                    position = rows.minOf { it.position },
                )
            }
            .filter { it.includes.isNotEmpty() }

    fun seedGroups(seedCategories: List<SeedKeywordCategory>): List<KeywordGroup> =
        seedCategories.mapIndexedNotNull { index, seed ->
            seed.keywords
                .takeIf { it.isNotEmpty() }
                ?.let { KeywordGroup(seed.name, includes = it, position = index) }
        }

    // ---- Learning restrictions ----

    // User correction: always a locked USER rule. Blank/short merchants and blank
    // categories are never learned (junk rows must not poison the mapping).
    fun userRuleFor(comment: String, category: String?): MerchantRuleCandidate? {
        val pattern = MerchantCategoryMemory.normalizeMerchant(comment)
        val target = category?.trim().orEmpty()
        if (pattern.length < MIN_MERCHANT_PATTERN_LENGTH || target.isBlank()) return null
        return MerchantRuleCandidate(
            pattern = pattern,
            category = target,
            lockedByUser = true,
            source = MerchantRuleSource.USER,
        )
    }

    // AI suggestion: unlocked, and never allowed to replace a locked user rule. An
    // existing unlocked rule for the same merchant may be refined by the model.
    fun aiRuleFor(
        comment: String,
        category: String?,
        existing: MerchantRuleCandidate? = null,
    ): MerchantRuleCandidate? {
        if (existing?.lockedByUser == true) return null
        val pattern = MerchantCategoryMemory.normalizeMerchant(comment)
        val target = category?.trim().orEmpty()
        if (pattern.length < MIN_MERCHANT_PATTERN_LENGTH || target.isBlank()) return null
        return MerchantRuleCandidate(
            pattern = pattern,
            category = target,
            lockedByUser = false,
            source = MerchantRuleSource.AI,
        )
    }

    // Backfill predicate: locked rows are the user's explicit intent and are never
    // rewritten; NULL and auto-assigned rows are fair game.
    fun shouldBackfill(category: String?, categoryLocked: Boolean): Boolean = !categoryLocked

    // The category a backfill would write, or null when the row already agrees.
    fun backfillTarget(
        category: String?,
        categoryLocked: Boolean,
        ruleCategory: String,
    ): String? = when {
        !shouldBackfill(category, categoryLocked) -> null
        category == ruleCategory -> null
        else -> ruleCategory
    }
}
