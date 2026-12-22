package com.danilkinkin.buckwheat.settings

/**
 * Which cards a surface renders and in what order.
 *
 * Persisted as one string per surface: `CARD:1,CARD:0,...` where `1` means visible and
 * `0` hidden. The position in the string is the display order (top to bottom).
 *
 * Parsing is tolerant: unknown ids are dropped, duplicate ids keep their first
 * occurrence, malformed flags count as visible, and ids missing from the stored value
 * are appended at the end in their default order. A blank/absent value means defaults.
 */
data class CardLayout<T : Enum<T>>(
    val order: List<T>,
    val hidden: Set<T>,
) {
    /** Cards to render, hidden ones removed, in the saved order. */
    fun visibleInOrder(): List<T> = order.filterNot { it in hidden }

    fun isVisible(card: T): Boolean = card !in hidden

    fun toggle(card: T): CardLayout<T> = copy(
        hidden = if (card in hidden) hidden - card else hidden + card,
    )

    fun moveUp(card: T): CardLayout<T> = move(card, -1)

    fun moveDown(card: T): CardLayout<T> = move(card, 1)

    fun reset(defaults: List<T>): CardLayout<T> = defaultLayout(defaults)

    private fun move(card: T, delta: Int): CardLayout<T> {
        val from = order.indexOf(card)
        val to = from + delta
        if (from < 0 || to !in order.indices) return this
        val moved = order.toMutableList()
        moved.removeAt(from)
        moved.add(to, card)
        return copy(order = moved)
    }

    fun encode(): String = order.joinToString(SEPARATOR) { card ->
        "${card.name}:${if (card in hidden) HIDDEN else VISIBLE}"
    }

    companion object {
        const val SEPARATOR = ","
        const val VISIBLE = "1"
        const val HIDDEN = "0"

        fun <T : Enum<T>> defaultLayout(defaults: List<T>): CardLayout<T> =
            CardLayout(order = defaults, hidden = emptySet())

        fun <T : Enum<T>> parse(raw: String?, defaults: List<T>): CardLayout<T> {
            if (raw.isNullOrBlank()) return defaultLayout(defaults)
            val known = defaults.associateBy { it.name.uppercase() }
            val order = LinkedHashSet<T>()
            val hidden = LinkedHashSet<T>()
            raw.split(SEPARATOR).forEach { token ->
                val parts = token.trim().split(':', limit = 2)
                val card = known[parts[0].trim().uppercase()] ?: return@forEach
                if (!order.add(card)) return@forEach
                if (parts.getOrNull(1)?.trim() == HIDDEN) hidden += card
            }
            return CardLayout(
                order = order.toList() + defaults.filterNot { it in order },
                hidden = hidden,
            )
        }
    }
}

// ── Home ────────────────────────────────────────────────────────────────────────
// Defaults are today's visual order, top to bottom. The Home column is a
// reverseLayout LazyColumn, so the screen reverses this list again when emitting items.

enum class HomeCard {
    /** Whole-budget card at the bottom of the Home history column. */
    BUDGET,

    /** Pending-capture review banner above the budget card. */
    CAPTURE_REVIEW,
}

val HOME_CARD_DEFAULT_ORDER = listOf(HomeCard.CAPTURE_REVIEW, HomeCard.BUDGET)

// ── Analytics ──────────────────────────────────────────────────────────────────

enum class AnalyticsCard {
    /** Month switcher row (only when finished periods exist). */
    PERIOD_SWITCHER,

    /** Spend/income/daily-average summary with the daily bars. */
    HERO_SUMMARY,

    /** Budget-paused banner with the re-apply action. */
    BUDGET_PAUSED,

    /** Overall budget card. */
    WHOLE_BUDGET,

    /** Rest-of-budget card next to the days-left card. */
    REST_AND_DAYS,

    /** Smallest and largest spend cards side by side. */
    MIN_MAX_SPENT,

    /** Number-of-spends card. */
    SPENDS_COUNT,

    /** Calendar heat-map (only for pre-migration data with a finish date). */
    SPENDS_CALENDAR,

    /** Category breakdown with caps. */
    SPEND_CATEGORIES,

    /** Category donut chart. */
    CATEGORIES_CHART,

    /** Spend trend over periods (only with a finish date). */
    SPENDS_TREND,

    /** Weekday spending bars (only with a finish date). */
    SPENDS_WEEKDAY,

    /** Compare-with-last-period card. */
    COMPARE_LAST_PERIOD,

    /** Rule-based insights section. */
    INSIGHTS,
}

val ANALYTICS_CARD_DEFAULT_ORDER = listOf(
    AnalyticsCard.PERIOD_SWITCHER,
    AnalyticsCard.HERO_SUMMARY,
    AnalyticsCard.BUDGET_PAUSED,
    AnalyticsCard.WHOLE_BUDGET,
    AnalyticsCard.REST_AND_DAYS,
    AnalyticsCard.MIN_MAX_SPENT,
    AnalyticsCard.SPENDS_COUNT,
    AnalyticsCard.SPENDS_CALENDAR,
    AnalyticsCard.SPEND_CATEGORIES,
    AnalyticsCard.CATEGORIES_CHART,
    AnalyticsCard.SPENDS_TREND,
    AnalyticsCard.SPENDS_WEEKDAY,
    AnalyticsCard.COMPARE_LAST_PERIOD,
    AnalyticsCard.INSIGHTS,
)
