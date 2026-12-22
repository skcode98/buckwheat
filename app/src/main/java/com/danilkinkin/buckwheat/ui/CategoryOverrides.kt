package com.danilkinkin.buckwheat.ui

import androidx.compose.ui.graphics.Color
import androidx.datastore.preferences.core.stringPreferencesKey
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import org.json.JSONObject

// Per-category appearance overrides, persisted as one functional preference string.
// Stored as JSON: {"FOOD":{"color":2,"emoji":"🍕"}} - category names can contain any
// character (they are user-created for custom categories), so JSON is the safe format.
val categoryOverridesStoreKey = stringPreferencesKey("categoryOverrides")

// The override picker only offers the app's validated categorical palette, so a stored
// color is a palette slot: light/dark tones and the high-contrast order still apply at
// render time and the existing contrast/CVD guarantees are inherited unchanged.
val CATEGORY_OVERRIDE_COLOR_SLOTS = CategoryPalette.lightColors.size

// Emoji are grapheme clusters of several code points (e.g. "🛍️"); this only rejects
// garbage, the picker restricts the actual choices.
private const val MAX_OVERRIDE_EMOJI_LENGTH = 16

/**
 * A user-picked color and/or icon for one category. Both fields are optional: an override
 * may change only the color, only the icon, or both. [isEmpty] means "no override".
 */
data class CategoryOverride(
    val colorIndex: Int? = null,
    val emoji: String? = null,
) {
    val isEmpty: Boolean get() = colorIndex == null && emoji == null

    // Drops out-of-range palette slots and unusable emoji instead of persisting them.
    fun normalized(): CategoryOverride = CategoryOverride(
        colorIndex = colorIndex?.takeIf { it in 0 until CATEGORY_OVERRIDE_COLOR_SLOTS },
        emoji = emoji
            ?.trim()
            ?.takeIf { value ->
                value.isNotEmpty() &&
                    value.length <= MAX_OVERRIDE_EMOJI_LENGTH &&
                    value.none { it.isISOControl() }
            },
    )
}

/**
 * Immutable map of category name -> [CategoryOverride]. Unset categories resolve exactly
 * like before (same automatic palette slot and emoji), so the default state changes nothing.
 */
class CategoryOverrides internal constructor(
    private val overrides: Map<String, CategoryOverride>,
) {
    val isEmpty: Boolean get() = overrides.isEmpty()

    /** Resolved override for [category], or null when it keeps its automatic look. */
    operator fun get(category: String?): CategoryOverride? =
        overrides[categoryOverrideKey(category)]?.takeIf { !it.isEmpty }

    /**
     * Palette slot for [category]: the override when set, otherwise the automatic [slot].
     * Central precedence rule shared by every renderer.
     */
    fun colorIndex(category: String?, automatic: Int): Int = get(category)?.colorIndex ?: automatic

    /** Icon for [category]: the override when set, otherwise [automatic]. */
    fun emoji(category: String?, automatic: String): String = get(category)?.emoji ?: automatic

    /** Sets (or with a null/empty [override] clears) one category and returns a new map. */
    fun withOverride(category: String, override: CategoryOverride?): CategoryOverrides {
        val key = categoryOverrideKey(category)
        val normalized = override?.normalized()
        if (key.isEmpty() || normalized == null || normalized.isEmpty) return without(category)
        return CategoryOverrides(overrides + (key to normalized))
    }

    /** Clears one category's override; other categories are untouched. */
    fun without(category: String?): CategoryOverrides {
        val key = categoryOverrideKey(category)
        if (key.isEmpty() || key !in overrides) return this
        return CategoryOverrides(overrides - key)
    }

    /** Deterministic JSON for DataStore; empty string when there is nothing to persist. */
    fun serialize(): String {
        if (overrides.isEmpty()) return ""
        val root = JSONObject()
        overrides.toSortedMap().forEach { (name, override) ->
            root.put(
                name,
                JSONObject().apply {
                    override.colorIndex?.let { put("color", it) }
                    override.emoji?.let { put("emoji", it) }
                },
            )
        }
        return root.toString()
    }

    override fun equals(other: Any?): Boolean =
        other is CategoryOverrides && other.overrides == overrides

    override fun hashCode(): Int = overrides.hashCode()

    override fun toString(): String = serialize()

    companion object {
        val EMPTY = CategoryOverrides(emptyMap())

        /** Tolerant parser: blank/garbage JSON is empty, invalid entries are dropped. */
        fun parse(raw: String?): CategoryOverrides {
            if (raw.isNullOrBlank()) return EMPTY
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return EMPTY
            val parsed = buildMap {
                root.keys().forEach { name ->
                    val key = categoryOverrideKey(name)
                    if (key.isEmpty()) return@forEach
                    val json = root.optJSONObject(name) ?: return@forEach
                    val override = CategoryOverride(
                        colorIndex = if (json.has("color")) json.optInt("color", -1) else null,
                        emoji = json.optString("emoji", "").takeIf { it.isNotBlank() },
                    ).normalized()
                    if (!override.isEmpty) put(key, override)
                }
            }
            return CategoryOverrides(parsed)
        }
    }
}

/** Central key for override lookups: built-in enum name or the raw custom category name. */
fun CategoryKey.overrideName(): String = when (this) {
    is CategoryKey.BuiltIn -> category.name
    is CategoryKey.Custom -> name
}

/**
 * Stable key for an override: built-in names are canonicalized through [SpendCategory] so
 * "food", "Food" and "FOOD" share one override; custom names are trimmed but kept verbatim.
 */
fun categoryOverrideKey(category: String?): String {
    val trimmed = category?.trim().orEmpty()
    if (trimmed.isEmpty()) return ""
    return SpendCategory.fromStored(trimmed)?.name ?: trimmed
}

/**
 * The palette slot a category gets without an override. Built-ins keep their enum order
 * slot, custom categories keep the deterministic name hash every renderer already used.
 */
fun automaticCategoryColorIndex(category: String?): Int {
    val key = categoryOverrideKey(category)
    if (key.isEmpty()) return 0
    val builtin = SpendCategory.fromStored(key)
    return if (builtin != null) {
        builtin.ordinal % CATEGORY_OVERRIDE_COLOR_SLOTS
    } else {
        Math.floorMod(key.hashCode(), CATEGORY_OVERRIDE_COLOR_SLOTS)
    }
}

/**
 * Automatic color for [category], including the neutral catch-all tone of OTHER. This is
 * exactly what the app rendered before overrides existed.
 */
fun automaticCategoryColor(
    category: String?,
    darkTheme: Boolean,
    highContrast: Boolean = false,
): Color =
    if (SpendCategory.fromStored(category?.trim()) == SpendCategory.OTHER) {
        CategoryPalette.neutral(darkTheme)
    } else {
        CategoryPalette.color(automaticCategoryColorIndex(category), darkTheme, highContrast)
    }

/**
 * Central color resolver: override slot first, automatic assignment otherwise. Every
 * category surface (chips, charts, timeline, settings) goes through this.
 */
fun CategoryOverrides.colorFor(
    category: String?,
    darkTheme: Boolean,
    highContrast: Boolean = false,
): Color =
    get(category)?.colorIndex
        ?.let { CategoryPalette.color(it, darkTheme, highContrast) }
        ?: automaticCategoryColor(category, darkTheme, highContrast)

/** Central icon resolver over [SpendCategory.emojiFor] plus the saved custom emoji. */
fun CategoryOverrides.categoryEmoji(category: String?, savedEmoji: String? = null): String =
    emoji(category, SpendCategory.emojiFor(category, savedEmoji))
