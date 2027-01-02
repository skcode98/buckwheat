package com.danilkinkin.buckwheat.tools

import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Pure JVM models and helpers for Buckwheat's period cycles, parsing rules, budget filters,
 * CSV import, bill splitting, goals/loans and assistant preferences. Kept free of Android and
 * Compose APIs so the behaviour is unit-testable.
 */

// ---------------------------------------------------------------- period cycles

enum class CycleKind { ALL_TIME, DATE_RANGE, PAST_DAYS, CYCLE }
enum class CycleUnit { DAY, WEEK, MONTH, YEAR }

data class PeriodCycleConfig(
    val kind: CycleKind = CycleKind.CYCLE,
    val every: Int = 1,
    val unit: CycleUnit = CycleUnit.MONTH,
    val start: LocalDate? = null,
    val rangeFrom: LocalDate? = null,
    val rangeTo: LocalDate? = null,
    val pastDays: Int = 30,
) {
    /** Returns an inclusive window; null means open-ended. */
    fun resolve(today: LocalDate): Pair<LocalDate?, LocalDate?> = when (kind) {
        CycleKind.ALL_TIME -> null to null
        CycleKind.DATE_RANGE -> rangeFrom to rangeTo
        CycleKind.PAST_DAYS -> today.minusDays((pastDays.coerceAtLeast(1) - 1).toLong()) to today
        CycleKind.CYCLE -> {
            if (unit == CycleUnit.DAY) {
                val length = every.coerceAtLeast(1).toLong()
                val anchor = start ?: today
                val days = ChronoUnit.DAYS.between(anchor, today)
                val cycles = if (days >= 0) days / length else 0
                val from = anchor.plusDays(cycles * length)
                from to from.plusDays(length - 1)
            } else {
                val length = every.coerceAtLeast(1)
                val anchor = start ?: LocalDate.of(today.year, today.month, 1)
                var from = anchor
                var to = cycleEnd(from, length, unit)
                var guard = 0
                while (today > to && guard++ < 10_000) {
                    from = to.plusDays(1)
                    to = cycleEnd(from, length, unit)
                }
                from to to
            }
        }
    }

    private fun cycleEnd(from: LocalDate, length: Int, unit: CycleUnit): LocalDate = when (unit) {
        CycleUnit.DAY -> from.plusDays((length - 1).toLong())
        CycleUnit.WEEK -> from.plusWeeks(length.toLong()).minusDays(1)
        CycleUnit.MONTH -> from.plusMonths(length.toLong()).minusDays(1)
        CycleUnit.YEAR -> from.plusYears(length.toLong()).minusDays(1)
    }

    fun encode(): String = listOf(
        kind.name, every.toString(), unit.name, start?.toString().orEmpty(),
        rangeFrom?.toString().orEmpty(), rangeTo?.toString().orEmpty(), pastDays.toString(),
    ).joinToString(",")

    companion object {
        fun decode(raw: String?): PeriodCycleConfig {
            if (raw.isNullOrBlank()) return PeriodCycleConfig()
            val p = raw.split(",")
            fun date(i: Int) = p.getOrNull(i)?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            return PeriodCycleConfig(
                kind = p.getOrNull(0)?.let { runCatching { CycleKind.valueOf(it) }.getOrNull() } ?: CycleKind.CYCLE,
                every = p.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                unit = p.getOrNull(2)?.let { runCatching { CycleUnit.valueOf(it) }.getOrNull() } ?: CycleUnit.MONTH,
                start = date(3), rangeFrom = date(4), rangeTo = date(5),
                pastDays = p.getOrNull(6)?.toIntOrNull()?.coerceAtLeast(1) ?: 30,
            )
        }
    }
}

fun periodCyclePreset(kind: CycleKind, today: LocalDate, days: Int = 30): Pair<LocalDate?, LocalDate?> =
    PeriodCycleConfig(kind = kind, pastDays = days).resolve(today)

// ---------------------------------------------------------------- dashboard config

data class DashboardConfig(
    val enabled: Boolean = false,
    val visibility: Map<String, Boolean> = DEFAULT_VISIBILITY,
    val order: List<String> = DEFAULT_ORDER,
    val fullScreen: Set<String> = emptySet(),
    val pinnedGoalIds: Set<Long> = emptySet(),
    val pinnedAccountIds: Set<Long> = emptySet(),
    val cycles: Map<String, PeriodCycleConfig> = emptyMap(),
) {
    fun isVisible(key: String): Boolean = visibility[key] ?: true
    fun cycleFor(key: String): PeriodCycleConfig = cycles[key] ?: PeriodCycleConfig()

    fun withVisibility(key: String, value: Boolean) =
        copy(visibility = visibility + (key to value))

    fun withFullScreen(key: String, value: Boolean) =
        copy(fullScreen = if (value) fullScreen + key else fullScreen - key)

    fun withPinnedGoal(id: Long, pinned: Boolean) =
        copy(pinnedGoalIds = if (pinned) pinnedGoalIds + id else pinnedGoalIds - id)

    fun withPinnedAccount(id: Long, pinned: Boolean) =
        copy(pinnedAccountIds = if (pinned) pinnedAccountIds + id else pinnedAccountIds - id)

    fun withCycle(key: String, cycle: PeriodCycleConfig) = copy(cycles = cycles + (key to cycle))

    /** Restore one dashboard card to its default visibility, position, size and cycle. */
    fun resetKey(key: String): DashboardConfig = copy(
        visibility = visibility + (key to (DEFAULT_VISIBILITY[key] ?: true)),
        order = DEFAULT_ORDER + order.filter { it !in DEFAULT_ORDER },
        fullScreen = fullScreen - key,
        cycles = cycles - key,
    )

    fun move(key: String, delta: Int): DashboardConfig {
        val list = orderedKeys().toMutableList()
        val from = list.indexOf(key)
        if (from < 0) return this
        val to = (from + delta).coerceIn(0, list.lastIndex)
        if (from == to) return this
        list.removeAt(from)
        list.add(to, key)
        return copy(order = list)
    }

    /** Order normalised to contain every known key exactly once (unknown keys kept at end). */
    fun orderedKeys(): List<String> {
        val known = DEFAULT_ORDER
        val result = order.filter { it in known }.distinct().toMutableList()
        for (k in known) if (k !in result) result.add(k)
        order.filter { it !in known }.distinct().forEach { result.add(it) }
        return result
    }

    fun encode(): String = listOf(
        enabled.toString(),
        visibility.entries.joinToString(";") { "${it.key}=${it.value}" },
        order.joinToString(";"),
        fullScreen.joinToString(";"),
        pinnedGoalIds.sorted().joinToString(";"),
        pinnedAccountIds.sorted().joinToString(";"),
        cycles.entries.joinToString(";") { enc(it.key) + "=" + enc(it.value.encode()) },
    ).joinToString("|")

    companion object {
        val DEFAULT_ORDER = listOf("budget", "highlights", "week", "categories", "trends", "recent", "goals", "tools")
        val DEFAULT_VISIBILITY = mapOf(
            "enabled" to false, "budget" to true, "highlights" to true, "week" to true,
            "categories" to true, "trends" to true, "recent" to true, "goals" to true, "tools" to true,
        )

        fun decode(raw: String?): DashboardConfig {
            if (raw.isNullOrBlank()) return DashboardConfig()
            val p = raw.split("|")
            val vis = p.getOrNull(1).orEmpty().split(";").filter { it.contains("=") }.associate {
                val i = it.indexOf('=')
                it.substring(0, i) to it.substring(i + 1).toBooleanStrictOrNull().let { v -> v ?: true }
            }
            val order = p.getOrNull(2).orEmpty().split(";").filter { it.isNotBlank() }
            val full = p.getOrNull(3).orEmpty().split(";").filter { it.isNotBlank() }.toSet()
            val goals = p.getOrNull(4).orEmpty().split(";").mapNotNull { it.toLongOrNull() }.toSet()
            val accounts = p.getOrNull(5).orEmpty().split(";").mapNotNull { it.toLongOrNull() }.toSet()
            val cycles = p.getOrNull(6).orEmpty().split(";").filter { it.contains("=") }.associate {
                val i = it.indexOf('=')
                dec(it.substring(0, i)) to PeriodCycleConfig.decode(dec(it.substring(i + 1)))
            }
            return DashboardConfig(
                enabled = p.getOrNull(0)?.toBooleanStrictOrNull() ?: false,
                visibility = DEFAULT_VISIBILITY + vis,
                order = order.ifEmpty { DEFAULT_ORDER },
                fullScreen = full, pinnedGoalIds = goals, pinnedAccountIds = accounts, cycles = cycles,
            )
        }
    }
}

internal fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
internal fun dec(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

// ---------------------------------------------------------------- search filters

data class SearchFilters(
    val query: String = "",
    val minAmount: String = "",
    val maxAmount: String = "",
    val category: String? = null,
    val dateFrom: LocalDate? = null,
    val dateTo: LocalDate? = null,
    val tagWords: String = "",
) {
    val isActive: Boolean
        get() = minAmount.isNotBlank() || maxAmount.isNotBlank() || category != null ||
            dateFrom != null || dateTo != null || tagWords.isNotBlank()

    fun encode(): String = listOf(
        enc(query), enc(minAmount), enc(maxAmount), enc(category.orEmpty()),
        dateFrom?.toString().orEmpty(), dateTo?.toString().orEmpty(), enc(tagWords),
    ).joinToString("|")

    companion object {
        fun decode(raw: String?): SearchFilters {
            if (raw.isNullOrBlank()) return SearchFilters()
            val p = raw.split("|")
            fun opt(i: Int) = p.getOrNull(i)?.takeIf { it.isNotBlank() }?.let(::dec)
            return SearchFilters(
                query = dec(p.getOrNull(0).orEmpty()),
                minAmount = dec(p.getOrNull(1).orEmpty()),
                maxAmount = dec(p.getOrNull(2).orEmpty()),
                category = opt(3),
                dateFrom = p.getOrNull(4)?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                dateTo = p.getOrNull(5)?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                tagWords = dec(p.getOrNull(6).orEmpty()),
            )
        }
    }
}

data class ParsedQuery(
    val freeText: String = "",
    val minAmount: BigDecimal? = null,
    val maxAmount: BigDecimal? = null,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val tags: List<String> = emptyList(),
    val category: String? = null,
)

private val AMOUNT_TOKEN = Regex("^(amount\\s*)?(>=|<=|>|<|=|:)?\\s*(-?\\d+(?:[.,]\\d+)?)$", RegexOption.IGNORE_CASE)

/**
 * Natural search syntax:
 *   amount comparisons: `>100`, `<=50`, `amount:25`, `10..50`
 *   dates: `from:2026-01-01`, `to:2026-03-31`, `date:2026-02` (whole month), `after:...`, `before:...`
 *   tag: `#food`, `tag:food`; category: `category:food` (use `category:"eating out"`)
 * Free words are kept in order for plain text matching.
 */
fun parseNaturalQuery(raw: String, today: LocalDate = LocalDate.now()): ParsedQuery {
    val free = mutableListOf<String>()
    var min: BigDecimal? = null
    var max: BigDecimal? = null
    var from: LocalDate? = null
    var to: LocalDate? = null
    var tags = mutableListOf<String>()
    var category: String? = null

    fun money(s: String): BigDecimal? =
        runCatching { BigDecimal(s.replace(',', '.').replace(" ", "")) }.getOrNull()

    val tokens = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    var i = 0
    while (i < tokens.size) {
        val t = tokens[i]
        val lower = t.lowercase(Locale.ROOT)
        when {
            t.contains("..") && !lower.startsWith("date:") -> {
                val parts = t.split("..", limit = 2)
                money(parts.getOrNull(0).orEmpty())?.let { min = it }
                money(parts.getOrNull(1).orEmpty())?.let { max = it }
            }
            lower.startsWith("#") && t.length > 1 -> tags.add(t.drop(1))
            lower.startsWith("tag:") -> t.substringAfter(':').takeIf { it.isNotBlank() }?.let { tags.add(it) }
            lower.startsWith("category:") -> {
                var rest = t.substringAfter(':')
                if (rest.startsWith("\"") && !rest.endsWith("\"") && i + 1 < tokens.size) {
                    i++
                    rest = "$rest ${tokens[i]}"
                }
                category = rest.trim('"').takeIf { it.isNotBlank() }
            }
            lower.startsWith("from:") || lower.startsWith("after:") -> {
                val v = t.substringAfter(':'); parseDateToken(v)?.let { from = it }
            }
            lower.startsWith("to:") || lower.startsWith("before:") -> {
                val v = t.substringAfter(':'); parseDateToken(v)?.let { to = it }
            }
            lower.startsWith("date:") -> {
                val v = t.substringAfter(':')
                val d = parseDateToken(v)
                if (d != null) {
                    from = d; to = if (v.matches(Regex("\\d{4}-\\d{2}"))) d.plusMonths(1).minusDays(1) else d
                }
            }
            AMOUNT_TOKEN.matches(t) -> {
                val m = AMOUNT_TOKEN.matchEntire(t)
                if (m == null) {
                    free.add(t)
                } else {
                    val op = m.groupValues[2].ifEmpty { "=" }
                    val value = money(m.groupValues[3])
                    if (value == null) {
                        free.add(t)
                    } else {
                        when (op) {
                            ">" -> min = value
                            ">=" -> min = value
                            "<" -> max = value
                            "<=" -> max = value
                            "=", ":" -> { min = value; max = value }
                        }
                    }
                }
            }
            else -> free.add(t)
        }
        i++
    }
    return ParsedQuery(free.joinToString(" "), min, max, from, to, tags, category)
}

private fun parseDateToken(v: String): LocalDate? {
    val s = v.trim()
    return when {
        s.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) -> runCatching { LocalDate.parse(s) }.getOrNull()
        s.matches(Regex("\\d{4}-\\d{2}")) -> runCatching { LocalDate.parse("$s-01") }.getOrNull()
        s.matches(Regex("\\d{4}")) -> runCatching { LocalDate.of(s.toInt(), 1, 1) }.getOrNull()
        else -> null
    }
}

data class SearchableRow(
    val text: String,
    val comment: String,
    val category: String,
    val amount: BigDecimal,
    val date: LocalDate,
    val tags: String,
)

fun SearchableRow.matchesQuery(query: String, filters: SearchFilters, today: LocalDate = LocalDate.now()): Boolean {
    val parsed = parseNaturalQuery(query, today)
    val min = filters.minAmount.takeIf { it.isNotBlank() }?.let { moneyOrNull(it) }
    val max = filters.maxAmount.takeIf { it.isNotBlank() }?.let { moneyOrNull(it) }
    if (min != null && amount < min) return false
    if (max != null && amount > max) return false
    if (parsed.minAmount != null && amount < parsed.minAmount) return false
    if (parsed.maxAmount != null && amount > parsed.maxAmount) return false
    val from = filters.dateFrom ?: parsed.from
    val to = filters.dateTo ?: parsed.to
    if (from != null && date < from) return false
    if (to != null && date > to) return false
    val cat = filters.category ?: parsed.category
    if (cat != null && !category.equals(cat, ignoreCase = true)) return false
    val tagFilter = (filters.tagWords.split(Regex("\\s+")).filter { it.isNotBlank() } + parsed.tags)
    if (tagFilter.isNotEmpty() && tagFilter.any { !tags.contains(it, ignoreCase = true) }) return false
    if (parsed.freeText.isNotBlank()) {
        val needle = parsed.freeText.trim()
        val hay = listOf(text, comment, category, tags).joinToString(" ")
        if (!hay.contains(needle, ignoreCase = true)) return false
    }
    return true
}

private fun moneyOrNull(s: String): BigDecimal? =
    runCatching { BigDecimal(s.trim().replace(',', '.')) }.getOrNull()

// ---------------------------------------------------------------- associated titles

data class AssociatedTitle(
    val title: String,
    val category: String,
    val exactMatch: Boolean = false,
    val order: Int = 0,
)

/** Existing title+category moves to the front (highest order) instead of duplicating. */
fun upsertAssociatedTitle(
    entries: List<AssociatedTitle>,
    title: String,
    category: String,
    exactMatch: Boolean = false,
): List<AssociatedTitle> {
    val clean = title.trim()
    if (clean.isEmpty() || category.isBlank()) return entries
    val remaining = entries.filterNot { it.title.equals(clean, ignoreCase = true) && it.category == category }
    val top = (entries.maxOfOrNull { it.order } ?: 0) + 1
    return (listOf(AssociatedTitle(clean, category, exactMatch, top)) + remaining).sortedByDescending { it.order }
}

fun removeAssociatedTitle(entries: List<AssociatedTitle>, title: String, category: String): List<AssociatedTitle> =
    entries.filterNot { it.title.equals(title, ignoreCase = true) && it.category == category }

fun matchAssociatedTitle(entries: List<AssociatedTitle>, input: String): AssociatedTitle? {
    val q = input.trim()
    if (q.isEmpty()) return null
    val ordered = entries.sortedByDescending { it.order }
    return ordered.firstOrNull { it.exactMatch && it.title.equals(q, ignoreCase = true) }
        ?: ordered.firstOrNull { it.title.equals(q, ignoreCase = true) }
        // Non-exact rules match a transaction title that contains the saved phrase.
        ?: ordered.firstOrNull {
            !it.exactMatch && q.contains(it.title.trim(), ignoreCase = true)
        }
}

fun associatedTitleSuggestions(entries: List<AssociatedTitle>, input: String, limit: Int = 5): List<AssociatedTitle> {
    val q = input.trim()
    if (q.isEmpty()) return emptyList()
    return entries.sortedByDescending { it.order }
        .filter { !it.exactMatch && it.title.contains(q, ignoreCase = true) }
        .take(limit)
}

// ---------------------------------------------------------------- anchor parsing templates

data class AnchorTemplate(
    val name: String,
    val contains: String = "",
    val titleBefore: String = "",
    val titleAfter: String = "",
    val amountBefore: String = "",
    val amountAfter: String = "",
    val defaultCategory: String = "",
    val walletName: String = "",
    val ignore: Boolean = false,
) {
    fun matchesSource(message: String): Boolean =
        contains.isBlank() || message.contains(contains, ignoreCase = true)

    fun extractBetween(message: String, before: String, after: String): String? {
        val start = if (before.isBlank()) 0 else {
            val idx = message.indexOf(before, ignoreCase = true)
            if (idx < 0) return null
            idx + before.length
        }
        val end = if (after.isBlank()) message.length else {
            val idx = message.indexOf(after, startIndex = start, ignoreCase = true)
            if (idx < 0) return null
            idx
        }
        if (end < start) return null
        return message.substring(start, end).trim()
    }

    fun extractTitle(message: String): String? =
        extractBetween(message, titleBefore, titleAfter)?.trim()?.takeIf { it.isNotEmpty() }

    fun extractAmount(message: String): BigDecimal? {
        val raw = extractBetween(message, amountBefore, amountAfter) ?: return null
        return parseFirstMoney(raw)
    }

    fun validationErrors(): List<String> = buildList {
        if (name.isBlank()) add("Template name is required")
        if (titleBefore.isBlank() && titleAfter.isBlank()) add("Bridge at least one title anchor")
        if (amountBefore.isBlank() && amountAfter.isBlank()) add("Bridge at least one amount anchor")
    }
}

fun parseFirstMoney(raw: String): BigDecimal? {
    val match = Regex("-?\\d[\\d.,]*").find(raw) ?: return null
    var s = match.value
    val lastSep = maxOf(s.lastIndexOf('.'), s.lastIndexOf(','))
    if (lastSep >= 0) {
        val fracLen = s.length - lastSep - 1
        // Treat as decimal separator only when 1-2 trailing digits; otherwise thousands grouping.
        s = if (fracLen in 1..2) s.substring(0, lastSep).replace(".", "").replace(",", "") +
            "." + s.substring(lastSep + 1)
        else s.replace(".", "").replace(",", "")
    }
    return runCatching { BigDecimal(s).abs() }.getOrNull()
}

data class TemplatePreview(
    val matches: Boolean,
    val title: String?,
    val amount: BigDecimal?,
    val nonEmpty: Boolean,
)

fun previewAnchorTemplate(template: AnchorTemplate, message: String): TemplatePreview {
    if (!template.matchesSource(message)) return TemplatePreview(false, null, null, false)
    val title = template.extractTitle(message)
    val amount = template.extractAmount(message)
    return TemplatePreview(true, title, amount, !title.isNullOrBlank() || amount != null)
}

// ---------------------------------------------------------------- budget transaction filters

data class BudgetTransactionFilters(
    val includeIncome: Boolean = false,
    val includeDebtCredit: Boolean = false,
    val includeTransfers: Boolean = false,
    val addedOnly: Boolean = false,
    val includedCategories: Set<String> = emptySet(),
    val excludedCategories: Set<String> = emptySet(),
) {
    fun accepts(tx: FilterableTransaction): Boolean {
        if (tx.isIncome && !includeIncome) return false
        if (tx.isDebtOrCredit && !includeDebtCredit) return false
        if (tx.isTransfer && !includeTransfers) return false
        if (addedOnly && !tx.addedToBudget) return false
        if (includedCategories.isNotEmpty() && tx.category !in includedCategories) return false
        if (tx.category in excludedCategories) return false
        return true
    }

    fun encode(): String = listOf(
        includeIncome, includeDebtCredit, includeTransfers, addedOnly,
        enc(includedCategories.joinToString("\u001f")), enc(excludedCategories.joinToString("\u001f")),
    ).joinToString("|")

    companion object {
        fun decode(raw: String?): BudgetTransactionFilters {
            if (raw.isNullOrBlank()) return BudgetTransactionFilters()
            val p = raw.split("|")
            fun set(i: Int) = p.getOrNull(i).orEmpty().let(::dec).split("\u001f").filter { it.isNotBlank() }.toSet()
            return BudgetTransactionFilters(
                includeIncome = p.getOrNull(0)?.toBooleanStrictOrNull() ?: false,
                includeDebtCredit = p.getOrNull(1)?.toBooleanStrictOrNull() ?: false,
                includeTransfers = p.getOrNull(2)?.toBooleanStrictOrNull() ?: false,
                addedOnly = p.getOrNull(3)?.toBooleanStrictOrNull() ?: false,
                includedCategories = set(4), excludedCategories = set(5),
            )
        }
    }
}

data class FilterableTransaction(
    val amount: BigDecimal,
    val category: String,
    val isIncome: Boolean = false,
    val isDebtOrCredit: Boolean = false,
    val isTransfer: Boolean = false,
    val addedToBudget: Boolean = true,
)

data class BudgetFilterPreview(
    val includedCount: Int,
    val totalCount: Int,
    val total: BigDecimal,
)

fun budgetFilterPreview(
    transactions: List<FilterableTransaction>,
    filters: BudgetTransactionFilters,
): BudgetFilterPreview {
    val included = transactions.filter(filters::accepts)
    val total = included.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.amount.abs() }
    return BudgetFilterPreview(included.size, transactions.size, total)
}

fun formatPercent(value: Double, precision: Int = 0, locale: Locale = Locale.getDefault()): String {
    val digits = precision.coerceIn(0, 2)
    val format = java.text.NumberFormat.getPercentInstance(locale)
    format.minimumFractionDigits = digits
    format.maximumFractionDigits = digits
    return format.format(value / 100.0)
}

// ---------------------------------------------------------------- budget category limits

enum class LimitMode { ABSOLUTE, PERCENT }

data class BudgetCategoryLimit(
    val category: String,
    val value: BigDecimal,
    val mode: LimitMode = LimitMode.ABSOLUTE,
) {
    fun resolve(budget: BigDecimal): BigDecimal = when (mode) {
        LimitMode.ABSOLUTE -> value.max(BigDecimal.ZERO)
        LimitMode.PERCENT -> budget.max(BigDecimal.ZERO)
            .multiply(value.max(BigDecimal.ZERO))
            .divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
    }
}

enum class LimitStatus { OK, NEAR, OVER }

data class BudgetCategoryLimitRow(
    val category: String,
    val limit: BigDecimal,
    val spent: BigDecimal,
) {
    val remaining: BigDecimal get() = limit - spent
    val over: BigDecimal get() = (spent - limit).max(BigDecimal.ZERO)
    val percent: Int get() = if (limit > BigDecimal.ZERO)
        spent.multiply(BigDecimal(100)).divide(limit, 0, RoundingMode.HALF_UP).toInt().coerceAtLeast(0)
    else if (spent > BigDecimal.ZERO) 100 else 0
    val status: LimitStatus get() = when {
        limit > BigDecimal.ZERO && spent > limit -> LimitStatus.OVER
        limit > BigDecimal.ZERO && percent >= 80 -> LimitStatus.NEAR
        limit <= BigDecimal.ZERO && spent > BigDecimal.ZERO -> LimitStatus.OVER
        else -> LimitStatus.OK
    }
}

fun resolveBudgetCategoryRows(
    limits: List<BudgetCategoryLimit>,
    budget: BigDecimal,
    spentByCategory: Map<String, BigDecimal>,
): List<BudgetCategoryLimitRow> = limits.map {
    BudgetCategoryLimitRow(it.category, it.resolve(budget), spentByCategory[it.category] ?: BigDecimal.ZERO)
}

fun budgetCategoryTotals(rows: List<BudgetCategoryLimitRow>): Pair<BigDecimal, BigDecimal> =
    rows.fold(BigDecimal.ZERO to BigDecimal.ZERO) { acc, row ->
        acc.first + row.limit to acc.second + row.spent
    }

fun priorityBudgetLimitRows(
    rows: List<BudgetCategoryLimitRow>,
    limit: Int = 3,
): List<BudgetCategoryLimitRow> {
    if (limit <= 0) return emptyList()

    fun rank(status: LimitStatus): Int = when (status) {
        LimitStatus.OVER -> 0
        LimitStatus.NEAR -> 1
        LimitStatus.OK -> 2
    }

    return rows.sortedWith(
        compareBy<BudgetCategoryLimitRow> { rank(it.status) }
            .thenByDescending { it.over }
            .thenByDescending { it.percent }
            .thenBy { it.category.lowercase() },
    ).take(limit)
}

fun encodeBudgetCategoryLimits(limits: List<BudgetCategoryLimit>): String =
    limits.joinToString(";") { "${enc(it.category)}=${it.mode.name}:${it.value.toPlainString()}" }

fun decodeBudgetCategoryLimits(raw: String?): List<BudgetCategoryLimit> =
    raw.orEmpty().split(";").filter { it.contains("=") && it.contains(":") }.mapNotNull {
        val i = it.indexOf('=')
        val j = it.indexOf(':', i + 1)
        if (j < 0) return@mapNotNull null
        val cat = dec(it.substring(0, i))
        val mode = runCatching { LimitMode.valueOf(it.substring(i + 1, j)) }.getOrNull() ?: return@mapNotNull null
        val value = it.substring(j + 1).toBigDecimalOrNull() ?: return@mapNotNull null
        BudgetCategoryLimit(cat, value, mode)
    }

// ---------------------------------------------------------------- bulk selection

fun selectionRange(uids: List<String>, anchor: String, target: String): Set<String> {
    val a = uids.indexOf(anchor)
    val b = uids.indexOf(target)
    if (a < 0 || b < 0) return if (target in uids) setOf(target) else emptySet()
    return uids.subList(minOf(a, b), maxOf(a, b) + 1).toSet()
}

/** Index of the row containing a y coordinate within stacked row bounds (top, bottom). */
fun rowIndexAt(rowBounds: List<Pair<Float, Float>>, y: Float): Int? =
    rowBounds.indexOfFirst { y >= it.first && y < it.second }.takeIf { it >= 0 }

fun <T> nextDragSelection(visited: Set<T>, uid: T): Pair<Set<T>, Boolean> =
    if (uid in visited) visited to false else (visited + uid) to true

// ---------------------------------------------------------------- CSV import wizard

data class CsvTable(val headers: List<String>, val rows: List<List<String>>)

/** RFC-4180-style parser: quoted fields, escaped quotes, embedded newlines, ragged rows padded. */
fun parseCsvTable(text: String): CsvTable {
    val clean = text.removePrefix("\uFEFF")
    val records = mutableListOf<MutableList<String>>()
    var field = StringBuilder()
    var row = mutableListOf<String>()
    var inQuotes = false
    var i = 0
    while (i < clean.length) {
        val c = clean[i]
        when {
            inQuotes && c == '"' && i + 1 < clean.length && clean[i + 1] == '"' -> { field.append('"'); i++ }
            c == '"' -> inQuotes = !inQuotes
            !inQuotes && (c == ',' || c == ';') -> { row.add(field.toString()); field = StringBuilder() }
            !inQuotes && (c == '\n' || c == '\r') -> {
                if (c == '\r' && i + 1 < clean.length && clean[i + 1] == '\n') i++
                row.add(field.toString()); field = StringBuilder()
                if (row.any { it.isNotBlank() }) records.add(row)
                row = mutableListOf()
            }
            else -> field.append(c)
        }
        i++
    }
    if (field.isNotEmpty() || row.isNotEmpty()) {
        row.add(field.toString())
        if (row.any { it.isNotBlank() }) records.add(row)
    }
    if (records.isEmpty()) return CsvTable(emptyList(), emptyList())
    val width = records.maxOf { it.size }
    val headers = records.first().mapIndexed { idx, v -> v.trim().takeIf { it.isNotBlank() } ?: "Column ${idx + 1}" }
    val paddedHeaders = if (headers.size < width) headers + (headers.size until width).map { "Column ${it + 1}" } else headers
    val rows = records.drop(1).map { r -> if (r.size < width) r + List(width - r.size) { "" } else r.take(width) }
    return CsvTable(paddedHeaders, rows)
}

enum class CsvField { DATE, AMOUNT, COMMENT, CATEGORY, TYPE, ACCOUNT }
enum class CsvDateFormat { AUTO, ISO_YMD, DMY_SLASH, MDY_SLASH, DMY_DOT }

data class CsvColumnMapping(
    val dateColumn: Int = -1,
    val amountColumn: Int = -1,
    val commentColumn: Int = -1,
    val categoryColumn: Int = -1,
    val typeColumn: Int = -1,
    val dateFormat: CsvDateFormat = CsvDateFormat.AUTO,
    val decimalComma: Boolean = false,
) {
    fun errors(): List<String> = buildList {
        if (dateColumn < 0) add("Assign a date column")
        if (amountColumn < 0) add("Assign an amount column")
        if (dateColumn >= 0 && dateColumn == amountColumn) add("Date and amount must be different columns")
    }

    fun encode(): String = listOf(
        dateColumn, amountColumn, commentColumn, categoryColumn, typeColumn, dateFormat.name, decimalComma,
    ).joinToString(",")

    companion object {
        fun decode(raw: String?): CsvColumnMapping {
            val p = raw.orEmpty().split(",")
            fun idx(i: Int) = p.getOrNull(i)?.toIntOrNull() ?: -1
            return CsvColumnMapping(
                idx(0), idx(1), idx(2), idx(3), idx(4),
                p.getOrNull(5)?.let { runCatching { CsvDateFormat.valueOf(it) }.getOrNull() } ?: CsvDateFormat.AUTO,
                p.getOrNull(6)?.toBooleanStrictOrNull() ?: false,
            )
        }
    }
}

private fun headerScore(header: String, vararg keys: String): Int {
    val h = header.lowercase(Locale.ROOT)
    return keys.count { h.contains(it) }
}

fun autoDetectCsvMapping(table: CsvTable): CsvColumnMapping {
    val headers = table.headers
    fun best(vararg keys: String): Int = headers.indices.maxByOrNull { headerScore(headers[it], *keys) }
        ?.takeIf { headerScore(headers[it], *keys) > 0 } ?: -1
    var date = best("date", "time", "дата", "datum", "fecha")
    var amount = best("amount", "sum", "total", "value", "cost", "price", "сумм", "betrag", "monto")
    val comment = best("comment", "note", "description", "title", "name", "memo", "beschreibung")
    val category = best("category", "cat", "group", "катег")
    val type = best("type", "income", "expense", "direction")
    // No header match: use the first two columns (default order: date, amount, ...).
    if (date < 0 && amount < 0) {
        if (headers.size > 0) date = 0
        if (headers.size > 1) amount = 1
    } else if (date < 0) date = headers.indices.firstOrNull { it != amount } ?: -1
    else if (amount < 0) amount = headers.indices.firstOrNull { it != date } ?: -1
    return CsvColumnMapping(date, amount, comment, category, type)
}

fun detectCsvDateFormat(values: List<String>): CsvDateFormat {
    val candidates = values.map { it.trim() }.filter { it.isNotEmpty() }
    if (candidates.isEmpty()) return CsvDateFormat.ISO_YMD
    if (candidates.all { it.matches(Regex("\\d{4}-\\d{1,2}-\\d{1,2}.*")) }) return CsvDateFormat.ISO_YMD
    if (candidates.all { it.matches(Regex("\\d{1,2}\\.\\d{1,2}\\.\\d{4}.*")) }) return CsvDateFormat.DMY_DOT
    val sample = candidates.firstOrNull { it.matches(Regex("\\d{1,2}/\\d{1,2}/\\d{4}.*")) }
    if (sample != null) {
        val first = sample.substringBefore('/').toIntOrNull() ?: 0
        val second = sample.substringAfter('/').substringBefore('/').toIntOrNull() ?: 0
        if (first > 12) return CsvDateFormat.DMY_SLASH
        if (second > 12) return CsvDateFormat.MDY_SLASH
        // Ambiguous (both <= 12): check all rows for a disambiguating value.
        for (v in candidates) {
            val a = v.substringBefore('/').toIntOrNull() ?: continue
            val b = v.substringAfter('/').substringBefore('/').toIntOrNull() ?: continue
            if (a > 12) return CsvDateFormat.DMY_SLASH
            if (b > 12) return CsvDateFormat.MDY_SLASH
        }
        return CsvDateFormat.DMY_SLASH
    }
    return CsvDateFormat.ISO_YMD
}

fun parseCsvDate(raw: String, format: CsvDateFormat): LocalDate? {
    val s = raw.trim().substringBefore(' ').substringBefore('T')
    if (s.isEmpty()) return null
    fun ymd(y: String, m: String, d: String) = runCatching {
        LocalDate.of(y.toInt(), m.toInt(), d.toInt())
    }.getOrNull()
    runCatching { LocalDate.parse(s) }.getOrNull()?.let { return it }
    Regex("(\\d{1,2})[/.](\\d{1,2})[/.](\\d{2,4})").matchEntire(s)?.let { m ->
        val sep = if (s.contains('.')) '.' else '/'
        val a = m.groupValues[1]; val b = m.groupValues[2]
        val y = m.groupValues[3].let { if (it.length == 2) "20$it" else it }
        val fmt = when (format) {
            CsvDateFormat.DMY_SLASH -> "dmy"
            CsvDateFormat.MDY_SLASH -> "mdy"
            CsvDateFormat.DMY_DOT -> if (sep == '.') "dmy" else detectCsvDateFormat(listOf(s)).let {
                if (it == CsvDateFormat.MDY_SLASH) "mdy" else "dmy"
            }
            else -> if ((a.toIntOrNull() ?: 0) > 12) "dmy" else if ((b.toIntOrNull() ?: 0) > 12) "mdy" else "dmy"
        }
        return if (fmt == "dmy") ymd(y, b, a) else ymd(y, a, b)
    }
    Regex("(\\d{4})/(\\d{1,2})/(\\d{1,2})").matchEntire(s)?.let { return ymd(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }
    return null
}

fun parseCsvAmount(raw: String, decimalComma: Boolean = false): BigDecimal? {
    val cleaned = raw.trim().replace(Regex("[^0-9,.'\\-]"), "").replace("'", "")
    if (cleaned.isEmpty()) return null
    val normalized = if (decimalComma) {
        cleaned.replace(".", "").replace(',', '.')
    } else {
        val lastDot = cleaned.lastIndexOf('.'); val lastComma = cleaned.lastIndexOf(',')
        when {
            lastComma > lastDot && cleaned.substring(lastComma + 1).length == 2 -> cleaned.replace(".", "").replace(',', '.')
            cleaned.count { it == ',' } == 1 && lastDot < 0 && cleaned.substring(lastComma + 1).length != 3 -> cleaned.replace(',', '.')
            else -> cleaned.replace(",", "")
        }
    }
    return runCatching { BigDecimal(normalized) }.getOrNull()
}

data class CsvImportRow(
    val date: LocalDate,
    val amount: BigDecimal,
    val comment: String,
    val category: String?,
    val isIncome: Boolean,
)

enum class CsvImportIssue { MISSING_DATE, MISSING_AMOUNT, NEGATIVE_AMOUNT }

data class CsvImportResult(
    val rows: List<CsvImportRow>,
    val issues: List<Pair<Int, CsvImportIssue>>,
) {
    val hasErrors: Boolean get() = issues.isNotEmpty()
}

fun buildCsvImportRows(table: CsvTable, mapping: CsvColumnMapping): CsvImportResult {
    val rows = mutableListOf<CsvImportRow>()
    val issues = mutableListOf<Pair<Int, CsvImportIssue>>()
    table.rows.forEachIndexed { index, r ->
        val date = parseCsvDate(r.getOrElse(mapping.dateColumn) { "" }, mapping.dateFormat)
        val amount = parseCsvAmount(r.getOrElse(mapping.amountColumn) { "" }, mapping.decimalComma)
        if (date == null) issues.add(index to CsvImportIssue.MISSING_DATE)
        if (amount == null) issues.add(index to CsvImportIssue.MISSING_AMOUNT)
        if (date != null && amount != null) {
            val typeText = r.getOrElse(mapping.typeColumn) { "" }.lowercase(Locale.ROOT)
            val isIncome = amount < BigDecimal.ZERO || typeText.contains("income") ||
                typeText.contains("credit") || typeText.contains("доход") || typeText.contains("einnahme")
            rows.add(CsvImportRow(
                date = date,
                amount = amount.abs(),
                comment = r.getOrElse(mapping.commentColumn) { "" }.trim(),
                category = r.getOrElse(mapping.categoryColumn) { "" }.trim().takeIf { it.isNotEmpty() },
                isIncome = isIncome,
            ))
        }
    }
    return CsvImportResult(rows, issues)
}

/** Sample universally-parseable template: ISO date, decimal point amount, signed income. */
fun sampleCsvTemplate(): String =
    "date,amount,comment,category,type\n" +
        "2026-01-15,-12.50,Coffee,Food,expense\n" +
        "2026-01-31,1500.00,Salary,Income,income\n"

// ---------------------------------------------------------------- bill splitter

data class SplitPerson(val id: String, val name: String, val percent: BigDecimal? = null)

data class BillItem(
    val id: String,
    val name: String,
    val cost: BigDecimal,
    val evenSplit: Boolean = true,
    val multiplier: BigDecimal? = null,
    /** When evenSplit is false: personId -> explicit share. */
    val customShares: Map<String, BigDecimal> = emptyMap(),
)

data class BillSplitResult(
    val personTotals: Map<String, BigDecimal>,
    val itemShares: Map<String, Map<String, BigDecimal>>,
    val unassigned: BigDecimal,
)

fun computeBillSplit(persons: List<SplitPerson>, items: List<BillItem>): BillSplitResult {
    val totals = linkedMapOf<String, BigDecimal>().apply { persons.forEach { put(it.id, BigDecimal.ZERO) } }
    val itemShares = linkedMapOf<String, Map<String, BigDecimal>>()
    var unassigned = BigDecimal.ZERO

    for (item in items) {
        val shares = linkedMapOf<String, BigDecimal>()
        val cost = item.cost.max(BigDecimal.ZERO)
        when {
            item.multiplier != null && item.multiplier > BigDecimal.ZERO -> {
                // multiplier = number of people sharing this item (even split across all persons).
                val n = if (persons.isEmpty()) BigDecimal.ONE else persons.size.toBigDecimal()
                val each = cost.divide(n, 4, RoundingMode.HALF_UP)
                persons.forEach { shares[it.id] = each }
            }
            item.evenSplit -> {
                val pctPeople = persons.filter { it.percent != null }
                val normalPeople = persons.filter { it.percent == null }
                if (pctPeople.isNotEmpty()) {
                    val pctTotal = pctPeople.sumOf { it.percent ?: BigDecimal.ZERO }
                    val pctPool = if (normalPeople.isEmpty()) cost else
                        cost.multiply(pctTotal.coerceAtMost(BigDecimal(100))).divide(BigDecimal(100), 4, RoundingMode.HALF_UP)
                    if (pctTotal > BigDecimal.ZERO) pctPeople.forEach { p ->
                        shares[p.id] = pctPool.multiply(p.percent ?: BigDecimal.ZERO)
                            .divide(pctTotal, 4, RoundingMode.HALF_UP)
                    }
                    if (normalPeople.isNotEmpty()) {
                        val rest = cost - pctPool
                        val each = rest.divide(normalPeople.size.toBigDecimal(), 4, RoundingMode.HALF_UP)
                        normalPeople.forEach { shares[it.id] = each }
                    }
                } else if (persons.isNotEmpty()) {
                    val each = cost.divide(persons.size.toBigDecimal(), 4, RoundingMode.HALF_UP)
                    persons.forEach { shares[it.id] = each }
                } else unassigned += cost
            }
            else -> {
                val assigned = item.customShares.filterKeys { id -> persons.any { it.id == id } }.values.sumOf { it }
                item.customShares.forEach { (id, amount) ->
                    if (persons.any { it.id == id }) shares[id] = amount.max(BigDecimal.ZERO)
                }
                unassigned += (cost - assigned).max(BigDecimal.ZERO)
            }
        }
        var itemSum = BigDecimal.ZERO
        shares.forEach { (id, amount) ->
            totals[id] = (totals[id] ?: BigDecimal.ZERO) + amount
            itemSum += amount
        }
        itemShares[item.id] = shares
    }
    return BillSplitResult(totals, itemShares, unassigned)
}

/** Greedy settlement suggestions (debtor pays creditor). */
fun settleBill(totals: Map<String, BigDecimal>): List<Triple<String, String, BigDecimal>> {
    if (totals.isEmpty()) return emptyList()
    val average = totals.values.fold(BigDecimal.ZERO) { a, b -> a + b }
        .divide(totals.size.toBigDecimal(), 4, RoundingMode.HALF_UP)
    val debtors = totals.map { it.key to (average - it.value) }.filter { it.second > BigDecimal("0.01") }
        .map { it.first to it.second }.toMutableList()
    val creditors = totals.map { it.key to (it.value - average) }.filter { it.second > BigDecimal("0.01") }
        .map { it.first to it.second }.toMutableList()
    val plan = mutableListOf<Triple<String, String, BigDecimal>>()
    var di = 0; var ci = 0
    while (di < debtors.size && ci < creditors.size) {
        val pay = minOf(debtors[di].second, creditors[ci].second)
        if (pay > BigDecimal("0.01")) plan.add(Triple(debtors[di].first, creditors[ci].first, pay.setScale(2, RoundingMode.HALF_UP)))
        debtors[di] = debtors[di].first to (debtors[di].second - pay)
        creditors[ci] = creditors[ci].first to (creditors[ci].second - pay)
        if (debtors[di].second <= BigDecimal("0.01")) di++
        if (creditors[ci].second <= BigDecimal("0.01")) ci++
    }
    return plan
}

// ---------------------------------------------------------------- automation / deep-link draft

data class AutomationDraft(
    val amount: BigDecimal? = null,
    val title: String = "",
    val note: String = "",
    val category: String? = null,
    val account: String? = null,
    val date: LocalDate? = null,
    val messageToParse: String? = null,
) {
    val isValid: Boolean get() = amount != null && amount > BigDecimal.ZERO
    fun encode(): String = listOf(
        amount?.toPlainString().orEmpty(), enc(title), enc(note), enc(category.orEmpty()),
        enc(account.orEmpty()), date?.toString().orEmpty(), enc(messageToParse.orEmpty()),
    ).joinToString("|")

    companion object {
        fun decode(raw: String?): AutomationDraft? {
            if (raw.isNullOrBlank()) return null
            val p = raw.split("|")
            return AutomationDraft(
                amount = p.getOrNull(0)?.takeIf { it.isNotBlank() }?.let(::parseFirstMoney),
                title = dec(p.getOrNull(1).orEmpty()), note = dec(p.getOrNull(2).orEmpty()),
                category = dec(p.getOrNull(3).orEmpty()).takeIf { it.isNotBlank() },
                account = dec(p.getOrNull(4).orEmpty()).takeIf { it.isNotBlank() },
                date = p.getOrNull(5)?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                messageToParse = dec(p.getOrNull(6).orEmpty()).takeIf { it.isNotBlank() },
            )
        }
    }
}

/**
 * Parses an automation payload: a flat JSON object, `key=value&...` params, or raw message text.
 * Recognised keys: amount, title/name, notes/note,
 * category, account/wallet, date/dateCreated, messageToParse.
 */
fun parseAutomationInput(input: String): AutomationDraft {
    val trimmed = input.trim()
    val map = linkedMapOf<String, String>()
    if (trimmed.startsWith("{")) {
        // Flat JSON object parser (string/number values); sufficient for deep-link payloads.
        val body = trimmed.removePrefix("{").removeSuffix("}")
        Regex("\"([^\"]+)\"\\s*:\\s*(\"((?:\\\\.|[^\"])*)\"|-?\\d+(?:\\.\\d+)?)").findAll(body).forEach { m ->
            val key = m.groupValues[1]
            val value = if (m.groupValues[3].isNotEmpty() || m.value.contains("\"\"")) m.groupValues[3] else m.groupValues[2]
            map[key] = value.replace("\\\"", "\"").replace("\\\\", "\\")
        }
    } else if (trimmed.contains("=") && !trimmed.contains(" ")) {
        trimmed.split("&", ";").forEach { pair ->
            val i = pair.indexOf('=')
            if (i > 0) map[dec(pair.substring(0, i)).lowercase(Locale.ROOT)] = dec(pair.substring(i + 1))
        }
    }
    fun pick(vararg keys: String): String? = keys.firstNotNullOfOrNull { k ->
        map.entries.firstOrNull { it.key.equals(k, ignoreCase = true) }?.value?.takeIf { it.isNotBlank() }
    }
    val message = pick("messageToParse", "message")
    if (map.isEmpty() && trimmed.isNotEmpty()) {
        return AutomationDraft(messageToParse = trimmed, amount = parseFirstMoney(trimmed), title = trimmed.take(60))
    }
    val dateRaw = pick("date", "dateCreated")
    val date = dateRaw?.substringBefore('T')?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val amountRaw = pick("amount", "value")
    return AutomationDraft(
        amount = amountRaw?.let(::parseFirstMoney),
        title = pick("title", "name").orEmpty(),
        note = pick("notes", "note").orEmpty(),
        category = pick("category", "categoryName"),
        account = pick("account", "wallet", "walletName", "accountName"),
        date = date ?: LocalDate.now(),
        messageToParse = message,
    )
}

// ---------------------------------------------------------------- goal / loan helpers

enum class LoanPolarity { NONE, LENT, BORROWED }

fun loanPolarityFor(income: Boolean, isLoan: Boolean): LoanPolarity = when {
    !isLoan -> LoanPolarity.NONE
    income -> LoanPolarity.LENT
    else -> LoanPolarity.BORROWED
}

data class GoalProgress(
    val target: BigDecimal,
    val saved: BigDecimal,
    val linked: BigDecimal,
    val remaining: BigDecimal,
    val fraction: Float,
    val completed: Boolean,
) {
    val total: BigDecimal get() = saved + linked
}

fun goalProgress(target: BigDecimal, saved: BigDecimal, linked: BigDecimal): GoalProgress {
    val t = target.max(BigDecimal.ZERO)
    val total = saved.max(BigDecimal.ZERO) + linked.max(BigDecimal.ZERO)
    val remaining = (t - total).max(BigDecimal.ZERO)
    val fraction = if (t > BigDecimal.ZERO) total.divide(t, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f) else 1f
    return GoalProgress(t, saved, linked, remaining, fraction, t > BigDecimal.ZERO && total >= t)
}

/** For a loan objective: amount still outstanding given original principal and repaid/collected amounts. */
fun loanOutstanding(principal: BigDecimal, paidBack: BigDecimal): BigDecimal =
    (principal.max(BigDecimal.ZERO) - paidBack.max(BigDecimal.ZERO)).max(BigDecimal.ZERO)

data class GoalLoanRow(
    val comment: String,
    val amount: BigDecimal,
    val income: Boolean,
)

data class GoalLoanTotals(
    val principal: BigDecimal,
    val paidBack: BigDecimal,
    val outstanding: BigDecimal,
    val fraction: Float,
)

/**
 * Repayment/collection rows linked to a loan goal. The principal direction depends on the
 * loan polarity: lent money leaves as an expense and comes back as income; borrowed money
 * arrives as income and is returned as an expense. Only rows carrying the goal marker count.
 */
fun goalLoanRepaymentRows(
    goalName: String,
    rows: List<GoalLoanRow>,
    polarity: LoanPolarity,
): List<GoalLoanRow> {
    if (polarity == LoanPolarity.NONE) return emptyList()
    val marker = goalAllocationComment(goalName)
    return rows.filter { row ->
        row.comment.trim() == marker && when (polarity) {
            LoanPolarity.LENT -> row.income
            LoanPolarity.BORROWED -> !row.income
            LoanPolarity.NONE -> false
        }
    }
}

/** Loan progress using the explicit goal target as principal and linked opposite-direction rows as repayments. */
fun goalLoanTotals(
    principal: BigDecimal,
    goalName: String,
    rows: List<GoalLoanRow>,
    polarity: LoanPolarity,
): GoalLoanTotals {
    val safePrincipal = principal.max(BigDecimal.ZERO)
    val paidBack = goalLoanRepaymentRows(goalName, rows, polarity)
        .fold(BigDecimal.ZERO) { acc, row -> acc + row.amount.abs() }
    val outstanding = loanOutstanding(safePrincipal, paidBack)
    val fraction = if (safePrincipal > BigDecimal.ZERO) {
        paidBack.divide(safePrincipal, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    return GoalLoanTotals(safePrincipal, paidBack, outstanding, fraction)
}

/** Comment marker used for transactions that allocate money into a savings goal. */
fun goalAllocationComment(goalName: String): String = "\u2192 ${goalName.trim()}"

/**
 * Sum of linked allocation transactions (comment equals [goalAllocationComment]) belonging
 * to [goalName]. Rows are (comment, amount) pairs in any order; non-matching rows are ignored.
 */
fun linkedGoalContributions(
    goalName: String,
    spends: List<Pair<String, BigDecimal>>,
): BigDecimal {
    val marker = goalAllocationComment(goalName)
    return spends.filter { it.first.trim() == marker }
        .fold(BigDecimal.ZERO) { acc, row -> acc + row.second }
}

fun loanPaidBackAmount(signedTransactions: List<BigDecimal>, polarity: LoanPolarity): BigDecimal = when (polarity) {
    LoanPolarity.NONE -> BigDecimal.ZERO
    // For a borrowed loan, negative/repayment entries are subtracted from principal; for a lent
    // loan, incoming repayments add toward what was paid back. Callers pass positive magnitudes
    // of the opposite-polarity (repayment/collection) transactions.
    LoanPolarity.BORROWED, LoanPolarity.LENT -> signedTransactions.fold(BigDecimal.ZERO) { a, b -> a + b.abs() }
}

// ---------------------------------------------------------------- extra app preferences

enum class KeypadLayout { LAYOUT_123, LAYOUT_789 }
enum class AnimationMode { ALL, MINIMAL, DISABLED }
enum class TextContrast { DEFAULT, HIGH }

data class ToolsExtras(
    val customNumberFormat: String = "",
    // Defaults mirror Buckwheat's existing keypad (789 top row, no extra zero key).
    val keypadLayout: KeypadLayout = KeypadLayout.LAYOUT_789,
    val extraZeroButton: Boolean = false,
    val percentPrecision: Int = 0,
    val firstDayOfWeek: Int = 1, // 1 = Monday ... 7 = Sunday, ISO
    val use24Hour: Boolean = true,
    val haptics: Boolean = true,
    val animationMode: AnimationMode = AnimationMode.ALL,
    val batterySaverSkipAnimations: Boolean = true,
    val textContrast: TextContrast = TextContrast.DEFAULT,
) {
    fun fastNumberFormat(sample: BigDecimal): String {
        val pattern = customNumberFormat.trim()
        if (pattern.isEmpty()) return sample.toPlainString()
        return runCatching { java.text.DecimalFormat(pattern).format(sample) }.getOrDefault(sample.toPlainString())
    }

    fun encode(): String = listOf(
        enc(customNumberFormat), keypadLayout.name, extraZeroButton, percentPrecision, firstDayOfWeek,
        use24Hour, haptics, animationMode.name, batterySaverSkipAnimations, textContrast.name,
    ).joinToString("|")

    companion object {
        fun decode(raw: String?): ToolsExtras {
            if (raw.isNullOrBlank()) return ToolsExtras()
            val p = raw.split("|")
            return ToolsExtras(
                customNumberFormat = dec(p.getOrNull(0).orEmpty()),
                keypadLayout = p.getOrNull(1)?.let { runCatching { KeypadLayout.valueOf(it) }.getOrNull() } ?: KeypadLayout.LAYOUT_789,
                extraZeroButton = p.getOrNull(2)?.toBooleanStrictOrNull() ?: false,
                percentPrecision = p.getOrNull(3)?.toIntOrNull()?.coerceIn(0, 2) ?: 0,
                firstDayOfWeek = p.getOrNull(4)?.toIntOrNull()?.coerceIn(1, 7) ?: 1,
                use24Hour = p.getOrNull(5)?.toBooleanStrictOrNull() ?: true,
                haptics = p.getOrNull(6)?.toBooleanStrictOrNull() ?: true,
                animationMode = p.getOrNull(7)?.let { runCatching { AnimationMode.valueOf(it) }.getOrNull() } ?: AnimationMode.ALL,
                batterySaverSkipAnimations = p.getOrNull(8)?.toBooleanStrictOrNull() ?: true,
                textContrast = p.getOrNull(9)?.let { runCatching { TextContrast.valueOf(it) }.getOrNull() } ?: TextContrast.DEFAULT,
            )
        }
    }
}
