package com.danilkinkin.buckwheat.tools

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * Lightweight persistence for Buckwheat's tools and display extras. Uses its own preferences file so
 * it never collides with the existing spending_home / DataStore keys. Values are stored as
 * pure, testable encoded strings from ToolsLogic.kt.
 */
object ToolsStore {
    const val FILE = "app_tools_prefs"
    private const val KEY_DASHBOARD = "dashboard_config"
    private const val KEY_EXTRAS = "extras"
    private const val KEY_TITLES = "associated_titles"
    private const val KEY_TEMPLATES = "anchor_templates"
    private const val KEY_BUDGET_FILTERS = "budget_filters"
    private const val KEY_LIMITS_PREFIX = "category_limits_"
    private const val KEY_BILL_PEOPLE = "bill_people"
    private const val KEY_BILL_ITEMS = "bill_items"
    private const val KEY_AUTOMATION = "automation_draft"
    private const val KEY_BUDGET_EXTRAS = "budget_extras"
    private const val KEY_GOAL_LOANS = "goal_loans"

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun dashboard(context: Context): DashboardConfig {
        val p = prefs(context)
        val raw = p.getString(KEY_DASHBOARD, null)
        if (raw != null) return DashboardConfig.decode(raw)
        // First run after upgrade: import the old boolean toggles from spending_home.
        val legacy = context.getSharedPreferences("spending_home", Context.MODE_PRIVATE)
        if (!legacy.contains("enabled")) return DashboardConfig()
        var vis = DashboardConfig.DEFAULT_VISIBILITY
        for (key in listOf("budget", "highlights", "week", "categories", "trends", "recent", "tools"))
            if (legacy.contains(key)) vis = vis + (key to legacy.getBoolean(key, true))
        return DashboardConfig(enabled = legacy.getBoolean("enabled", false), visibility = vis)
    }

    fun setDashboard(context: Context, config: DashboardConfig) {
        prefs(context).edit()
            .putString(KEY_DASHBOARD, config.encode())
            // Keep legacy readers (dashboardOption) in sync.
            .putBoolean("enabled", config.enabled)
            .putBoolean("budget", config.isVisible("budget"))
            .putBoolean("highlights", config.isVisible("highlights"))
            .putBoolean("week", config.isVisible("week"))
            .putBoolean("categories", config.isVisible("categories"))
            .putBoolean("trends", config.isVisible("trends"))
            .putBoolean("recent", config.isVisible("recent"))
            .putBoolean("tools", config.isVisible("tools"))
            .apply()
    }

    fun hasExtras(context: Context): Boolean = prefs(context).contains(KEY_EXTRAS)

    fun extras(context: Context): ToolsExtras =
        ToolsExtras.decode(prefs(context).getString(KEY_EXTRAS, null))

    fun setExtras(context: Context, extras: ToolsExtras) {
        prefs(context).edit().putString(KEY_EXTRAS, extras.encode()).apply()
        com.danilkinkin.buckwheat.util.NumberDisplayConfig.customNumberFormat =
            extras.customNumberFormat.trim()
    }

    fun titles(context: Context): List<AssociatedTitle> = decodeTitles(prefs(context).getString(KEY_TITLES, null))

    fun setTitles(context: Context, list: List<AssociatedTitle>) {
        prefs(context).edit().putString(KEY_TITLES, encodeTitles(list)).apply()
    }

    fun templates(context: Context): List<AnchorTemplate> = decodeTemplates(prefs(context).getString(KEY_TEMPLATES, null))

    fun setTemplates(context: Context, list: List<AnchorTemplate>) {
        prefs(context).edit().putString(KEY_TEMPLATES, encodeTemplates(list)).apply()
    }

    fun budgetFilters(context: Context): BudgetTransactionFilters =
        BudgetTransactionFilters.decode(prefs(context).getString(KEY_BUDGET_FILTERS, null))

    fun setBudgetFilters(context: Context, filters: BudgetTransactionFilters) {
        prefs(context).edit().putString(KEY_BUDGET_FILTERS, filters.encode()).apply()
    }

    fun limitsForPeriod(context: Context, periodKey: String): List<BudgetCategoryLimit> =
        decodeBudgetCategoryLimits(prefs(context).getString(KEY_LIMITS_PREFIX + periodKey, null))

    fun setLimitsForPeriod(context: Context, periodKey: String, limits: List<BudgetCategoryLimit>) {
        val edit = prefs(context).edit()
        if (limits.isEmpty()) edit.remove(KEY_LIMITS_PREFIX + periodKey)
        else edit.putString(KEY_LIMITS_PREFIX + periodKey, encodeBudgetCategoryLimits(limits))
        edit.apply()
    }

    fun billPeople(context: Context): List<SplitPerson> = decodeBillPeople(prefs(context).getString(KEY_BILL_PEOPLE, null))
    fun setBillPeople(context: Context, people: List<SplitPerson>) {
        prefs(context).edit().putString(KEY_BILL_PEOPLE, encodeBillPeople(people)).apply()
    }
    fun billItems(context: Context): List<BillItem> = decodeBillItems(prefs(context).getString(KEY_BILL_ITEMS, null))
    fun setBillItems(context: Context, items: List<BillItem>) {
        prefs(context).edit().putString(KEY_BILL_ITEMS, encodeBillItems(items)).apply()
    }

    fun automationDraft(context: Context): AutomationDraft? =
        AutomationDraft.decode(prefs(context).getString(KEY_AUTOMATION, null))
    fun setAutomationDraft(context: Context, draft: AutomationDraft?) {
        prefs(context).edit().apply {
            if (draft == null) remove(KEY_AUTOMATION) else putString(KEY_AUTOMATION, draft.encode())
        }.apply()
    }

    fun searchFilters(context: Context, page: String): SearchFilters {
        val p = prefs(context)
        val raw = p.getString("search_filters_$page", null)
        return if (raw != null) SearchFilters.decode(raw) else legacySearchFilters(p)
    }

    fun setSearchFilters(context: Context, page: String, filters: SearchFilters) {
        prefs(context).edit().putString("search_filters_$page", filters.encode()).apply()
    }

    // Read legacy HistoryFilterValues (min,max,category,month,tagWords) saved on old pages.
    private fun legacySearchFilters(p: SharedPreferences): SearchFilters {
        val old = p.getString("legacy_filters", null) ?: return SearchFilters()
        val parts = old.split("|")
        val month = parts.getOrNull(3).orEmpty()
        val monthDates = month.takeIf { it.isNotBlank() }?.let {
            runCatching { java.time.YearMonth.parse(it) }.getOrNull()
        }
        return SearchFilters(
            minAmount = parts.getOrNull(0).orEmpty(),
            maxAmount = parts.getOrNull(1).orEmpty(),
            category = parts.getOrNull(2)?.takeIf { it.isNotBlank() },
            dateFrom = monthDates?.atDay(1), dateTo = monthDates?.atEndOfMonth(),
            tagWords = parts.getOrNull(4).orEmpty(),
        )
    }

    fun budgetExtras(context: Context): BudgetExtras =
        BudgetExtras.decode(prefs(context).getString(KEY_BUDGET_EXTRAS, null))
    fun setBudgetExtras(context: Context, extras: BudgetExtras) {
        prefs(context).edit().putString(KEY_BUDGET_EXTRAS, extras.encode()).apply()
    }

    /** Loan polarity per goal id, stored outside the DB so no schema migration is needed. */
    fun goalLoans(context: Context): Map<Long, LoanPolarity> =
        decodeGoalLoans(prefs(context).getString(KEY_GOAL_LOANS, null))
    fun setGoalLoans(context: Context, map: Map<Long, LoanPolarity>) {
        val edit = prefs(context).edit()
        val encoded = encodeGoalLoans(map)
        if (encoded.isEmpty()) edit.remove(KEY_GOAL_LOANS) else edit.putString(KEY_GOAL_LOANS, encoded)
        edit.apply()
    }
}

fun encodeGoalLoans(map: Map<Long, LoanPolarity>): String =
    map.filterValues { it != LoanPolarity.NONE }
        .entries.joinToString("\u001e") { "${it.key}:${it.value.name}" }

fun decodeGoalLoans(raw: String?): Map<Long, LoanPolarity> =
    raw.orEmpty().split("\u001e").filter { it.isNotBlank() }.mapNotNull { part ->
        val i = part.indexOf(':')
        if (i <= 0) return@mapNotNull null
        val id = part.substring(0, i).toLongOrNull() ?: return@mapNotNull null
        val polarity = runCatching { LoanPolarity.valueOf(part.substring(i + 1)) }.getOrNull()
            ?: return@mapNotNull null
        if (polarity == LoanPolarity.NONE) null else id to polarity
    }.toMap()

data class BudgetExtras(
    val addedTransactionsOnly: Boolean = false,
    val includeIncome: Boolean = false,
    val includeTransfers: Boolean = false,
    val archivedBudgetCopies: List<ArchivedBudgetCopy> = emptyList(),
) {
    fun encode(): String = listOf(
        addedTransactionsOnly, includeIncome, includeTransfers,
        archivedBudgetCopies.joinToString("\u001e") { "${enc(it.name)}:${it.amount.toPlainString()}:${it.startEpochDay}:${it.finishEpochDay}:${it.spent.toPlainString()}" },
    ).joinToString("|")

    companion object {
        fun decode(raw: String?): BudgetExtras {
            if (raw.isNullOrBlank()) return BudgetExtras()
            val p = raw.split("|", limit = 4)
            val copies = p.getOrNull(3).orEmpty().split("\u001e").filter { it.isNotBlank() }.mapNotNull { part ->
                val f = part.split(":")
                if (f.size < 5) return@mapNotNull null
                ArchivedBudgetCopy(
                    name = dec(f[0]), amount = f[1].toBigDecimalOrNull() ?: return@mapNotNull null,
                    startEpochDay = f[2].toLongOrNull() ?: return@mapNotNull null,
                    finishEpochDay = f[3].toLongOrNull() ?: return@mapNotNull null,
                    spent = f[4].toBigDecimalOrNull() ?: return@mapNotNull null,
                )
            }
            return BudgetExtras(
                addedTransactionsOnly = p.getOrNull(0)?.toBooleanStrictOrNull() ?: false,
                includeIncome = p.getOrNull(1)?.toBooleanStrictOrNull() ?: false,
                includeTransfers = p.getOrNull(2)?.toBooleanStrictOrNull() ?: false,
                archivedBudgetCopies = copies,
            )
        }
    }
}

data class ArchivedBudgetCopy(
    val name: String,
    val amount: java.math.BigDecimal,
    val startEpochDay: Long,
    val finishEpochDay: Long,
    val spent: java.math.BigDecimal,
)

fun duplicateBudgetName(name: String): String = "$name (copy)"

/** Safe delete choices for a budget: keep transaction rows or delete them together. */
enum class BudgetDeleteMode { BUDGET_ONLY, BUDGET_AND_TRANSACTIONS }

fun deleteBudgetWarning(mode: BudgetDeleteMode, transactionCount: Int): String = when (mode) {
    BudgetDeleteMode.BUDGET_ONLY -> "Budget removed. $transactionCount transactions stay in history."
    BudgetDeleteMode.BUDGET_AND_TRANSACTIONS -> "Budget and $transactionCount transactions will be permanently deleted."
}

// --- wire codecs (kept here because they need no Android APIs) ---

fun encodeTitles(list: List<AssociatedTitle>): String = list.joinToString("\u001e") {
    listOf(enc(it.title), enc(it.category), it.exactMatch, it.order).joinToString("\u001f")
}

fun decodeTitles(raw: String?): List<AssociatedTitle> =
    raw.orEmpty().split("\u001e").filter { it.isNotBlank() }.mapNotNull { part ->
        val f = part.split("\u001f")
        if (f.size < 4) return@mapNotNull null
        AssociatedTitle(dec(f[0]), dec(f[1]), f[2].toBooleanStrictOrNull() ?: false, f[3].toIntOrNull() ?: 0)
    }

fun encodeTemplates(list: List<AnchorTemplate>): String = list.joinToString("\u001e") { t ->
    listOf(t.name, t.contains, t.titleBefore, t.titleAfter, t.amountBefore, t.amountAfter,
        t.defaultCategory, t.walletName, t.ignore).joinToString("\u001f") { enc(it.toString()) }
}

fun decodeTemplates(raw: String?): List<AnchorTemplate> =
    raw.orEmpty().split("\u001e").filter { it.isNotBlank() }.mapNotNull { part ->
        val f = part.split("\u001f")
        if (f.size < 9) return@mapNotNull null
        AnchorTemplate(
            name = dec(f[0]), contains = dec(f[1]), titleBefore = dec(f[2]),
            titleAfter = dec(f[3]), amountBefore = dec(f[4]), amountAfter = dec(f[5]),
            defaultCategory = dec(f[6]), walletName = dec(f[7]),
            ignore = dec(f[8]).toBooleanStrictOrNull() ?: false,
        )
    }

fun encodeBillPeople(list: List<SplitPerson>): String = list.joinToString("\u001e") {
    listOf(enc(it.id), enc(it.name), it.percent?.toPlainString().orEmpty()).joinToString("\u001f")
}

fun decodeBillPeople(raw: String?): List<SplitPerson> =
    raw.orEmpty().split("\u001e").filter { it.isNotBlank() }.mapNotNull { part ->
        val f = part.split("\u001f")
        if (f.size < 3) return@mapNotNull null
        SplitPerson(dec(f[0]), dec(f[1]), f[2].takeIf { it.isNotBlank() }?.toBigDecimalOrNull())
    }

fun encodeBillItems(list: List<BillItem>): String = list.joinToString("\u001e") { it ->
    val shares = it.customShares.entries.joinToString("\u001d") { e -> "${enc(e.key)}=${e.value.toPlainString()}" }
    listOf(enc(it.id), enc(it.name), it.cost.toPlainString(), it.evenSplit,
        it.multiplier?.toPlainString().orEmpty(), shares).joinToString("\u001f")
}

fun decodeBillItems(raw: String?): List<BillItem> =
    raw.orEmpty().split("\u001e").filter { it.isNotBlank() }.mapNotNull { part ->
        val f = part.split("\u001f")
        if (f.size < 6) return@mapNotNull null
        val shares = f[5].split("\u001d").filter { it.contains("=") }.associate {
            val i = it.indexOf('=')
            dec(it.substring(0, i)) to (it.substring(i + 1).toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO)
        }
        BillItem(dec(f[0]), dec(f[1]), f[2].toBigDecimalOrNull() ?: return@mapNotNull null,
            f[3].toBooleanStrictOrNull() ?: true,
            f[4].takeIf { it.isNotBlank() }?.toBigDecimalOrNull(), shares)
    }

/** Compose helper observing one preference value and handing back a writer. */
@Composable
fun <T> rememberToolsPref(read: (Context) -> T, write: (Context, T) -> Unit): Pair<T, (T) -> Unit> {
    val context = LocalContext.current
    var value by remember(context) { mutableStateOf(read(context)) }
    DisposableEffect(context) {
        val p = ToolsStore.prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> value = read(context) }
        p.registerOnSharedPreferenceChangeListener(listener)
        onDispose { p.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return value to { next ->
        value = next
        write(context, next)
    }
}

/** Observes category limits for one budget-period key, including edits made in another sheet. */
@Composable
fun rememberPeriodLimits(periodKey: String): List<BudgetCategoryLimit> {
    val context = LocalContext.current
    var limits by remember(periodKey) {
        mutableStateOf(ToolsStore.limitsForPeriod(context, periodKey))
    }
    DisposableEffect(context, periodKey) {
        val prefs = ToolsStore.prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            limits = ToolsStore.limitsForPeriod(context, periodKey)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return limits
}

@Composable
fun rememberDashboardConfig(): Pair<DashboardConfig, (DashboardConfig) -> Unit> =
    rememberToolsPref(ToolsStore::dashboard, ToolsStore::setDashboard)

@Composable
fun rememberToolsTitles(): List<AssociatedTitle> =
    rememberToolsPref(ToolsStore::titles, ToolsStore::setTitles).first

@Composable
fun rememberToolsExtras(): Pair<ToolsExtras, (ToolsExtras) -> Unit> =
    rememberToolsPref(ToolsStore::extras, ToolsStore::setExtras)
