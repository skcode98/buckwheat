package com.danilkinkin.buckwheat.agent.tools

import com.danilkinkin.buckwheat.agent.chart.ChartSpec
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

// Deterministic answer templates (plan §6): every number in these strings comes from the
// FactSheet built by Kotlin tools, never from a model. When the model is unavailable, its
// prose is rejected by NumberGuard, or it invents a number, the chat shows this template.
object AnswerTemplates {

    fun render(intent: AgentIntent, facts: JSONObject, currencyCode: String): String {
        val currency = currencyCode.ifBlank { "" }
        return when (intent) {
            AgentIntent.BUDGET_STATUS -> budgetStatus(facts, currency)
            AgentIntent.SPEND_SUMMARY -> spendSummary(facts, currency)
            AgentIntent.CATEGORY_BREAKDOWN -> categoryBreakdown(facts, currency)
            AgentIntent.DAILY_SERIES -> dailySeries(facts, currency)
            AgentIntent.TOP_MERCHANTS -> topMerchants(facts, currency)
            AgentIntent.TRANSACTION_SEARCH -> transactionSearch(facts, currency)
            AgentIntent.INCOME -> income(facts, currency)
            AgentIntent.GOALS -> goals(facts, currency)
            AgentIntent.RECURRING -> recurring(facts, currency)
            AgentIntent.FORECAST -> forecast(facts, currency)
            AgentIntent.COMPARE_PERIODS -> comparePeriods(facts, currency)
            AgentIntent.PERIOD_LIST -> periodList(facts, currency)
            AgentIntent.TREND -> trend(facts, currency)
            AgentIntent.WHAT_IF -> whatIf(facts, currency)
            AgentIntent.ADD_TRANSACTION -> budgetStatus(facts, currency)
            AgentIntent.DELETE_LAST -> budgetStatus(facts, currency)
            AgentIntent.CATEGORY_DELTA -> categoryDelta(facts, currency)
            AgentIntent.BIGGEST_EXPENSE -> biggestExpense(facts, currency)
            AgentIntent.YEAR_REVIEW -> yearReview(facts, currency)
            AgentIntent.ACCOUNT_BALANCE -> accountBalance(facts, currency)
            AgentIntent.GENERAL -> budgetStatus(facts, currency)
        }
    }

    private fun budgetStatus(facts: JSONObject, currency: String): String {
        val budget = money(facts, "budget")
        val spent = money(facts, "spent")
        val remaining = money(facts, "remaining")
        val percent = number(facts, "spentPercent")
        val daily = money(facts, "dailyBudget")
        val start = facts.optString("periodStart")
        val finish = facts.optString("periodFinish")
        val base = "For this period (${dateRange(start, finish)}) your budget is $budget $currency. " +
            "You have spent $spent $currency (${formatNumber(percent)}% of the budget), " +
            "leaving $remaining $currency. Your daily budget is $daily $currency."
        val projected = facts.optDoubleOrNull("forecastProjectedTotal") ?: return base
        return base + " At the current pace you are projected to spend " +
            "${formatMoney(projected)} $currency by the end of the period " +
            "(${formatNumber(facts.optDoubleOrNull("forecastProjectedPercent") ?: 0.0)}% of the budget)."
    }

    private fun spendSummary(facts: JSONObject, currency: String): String {
        val total = money(facts, "totalSpent")
        val count = count(facts, "transactionCount")
        val average = money(facts, "averageTransaction")
        return "Between ${facts.optString("from")} and ${facts.optString("to")} you spent " +
            "$total $currency across $count ${if (count == 1L) "transaction" else "transactions"}, " +
            "an average of $average $currency each."
    }

    private fun categoryBreakdown(facts: JSONObject, currency: String): String {
        val categories = facts.optJSONArray("categories") ?: JSONArray()
        if (categories.length() == 0) {
            return "No spending was recorded between ${facts.optString("from")} and ${facts.optString("to")}."
        }
        val parts = (0 until categories.length()).map { i ->
            val c = categories.getJSONObject(i)
            "${c.optString("name")} ${formatNumber(c.optDoubleOrNull("percent") ?: 0.0)}% (${money(c, "total")} $currency)"
        }
        return "Your spending between ${facts.optString("from")} and ${facts.optString("to")} breaks down as: " +
            parts.joinToString(", ") + "."
    }

    private fun dailySeries(facts: JSONObject, currency: String): String {
        val days = facts.optJSONArray("days") ?: JSONArray()
        val total = money(facts, "totalSpent")
        val average = money(facts, "averageDaily")
        if (days.length() == 0) {
            return "No spending was recorded between ${facts.optString("from")} and ${facts.optString("to")}."
        }
        val busiest = (0 until days.length())
            .map { days.getJSONObject(it) }
            .maxByOrNull { it.optDouble("total", 0.0) }
        val busiestText = busiest?.let {
            " Your busiest day was ${it.optString("date")} with ${formatNumber(it.optDouble("total"))} $currency."
        } ?: ""
        return "Between ${facts.optString("from")} and ${facts.optString("to")} you spent $total $currency in total, " +
            "an average of $average $currency per day.$busiestText"
    }

    private fun topMerchants(facts: JSONObject, currency: String): String {
        val merchants = facts.optJSONArray("merchants") ?: JSONArray()
        if (merchants.length() == 0) {
            return "No spending was recorded between ${facts.optString("from")} and ${facts.optString("to")}."
        }
        val parts = (0 until merchants.length()).map { i ->
            val m = merchants.getJSONObject(i)
            "${m.optString("name")} ${money(m, "total")} $currency (${count(m, "count")} times)"
        }
        return "Your biggest spending between ${facts.optString("from")} and ${facts.optString("to")}: " +
            parts.joinToString(", ") + "."
    }

    private fun yearReview(facts: JSONObject, currency: String): String {
        val year = facts.optInt("year")
        val spent = money(facts, "totalSpent")
        val income = money(facts, "totalIncome")
        val count = count(facts, "transactionCount")
        val topCategory = facts.optString("topCategory")
        val topMerchant = facts.optString("topMerchant")
        val biggestDay = facts.optString("biggestDay")
        val base = "Your $year in review: you spent $spent $currency and received " +
            "$income $currency across $count transactions."
        val extras = buildList {
            if (topCategory.isNotBlank()) {
                add("Top category: $topCategory (${money(facts, "topCategoryTotal")} $currency)")
            }
            if (topMerchant.isNotBlank()) {
                add("Top place: $topMerchant (${money(facts, "topMerchantTotal")} $currency)")
            }
            if (biggestDay.isNotBlank()) {
                add("Biggest day: $biggestDay (${money(facts, "biggestDayTotal")} $currency)")
            }
        }
        return if (extras.isEmpty()) base else base + " " + extras.joinToString(". ") + "."
    }

    private fun accountBalance(facts: JSONObject, currency: String): String {
        val accounts = facts.optJSONArray("accounts") ?: JSONArray()
        if (accounts.length() == 0) return "No accounts yet."
        val parts = (0 until accounts.length()).map { i ->
            val a = accounts.getJSONObject(i)
            val archived = if (a.optBoolean("archived")) " (archived)" else ""
            "${a.optString("name")}$archived: ${money(a, "balance")} $currency"
        }
        return "Account balances — total ${money(facts, "totalBalance")} $currency. " +
            parts.joinToString(", ") + "."
    }

    private fun biggestExpense(facts: JSONObject, currency: String): String {
        val amount = facts.optString("amount")
        if (amount.isBlank()) {
            return "No spending was recorded between ${facts.optString("from")} and ${facts.optString("to")}."
        }
        val comment = facts.optString("comment").ifBlank { SpendAggregator.NO_COMMENT_LABEL }
        return "Your biggest spend between ${facts.optString("from")} and ${facts.optString("to")} " +
            "was $amount $currency on ${facts.optString("date")} — $comment."
    }

    private fun transactionSearch(facts: JSONObject, currency: String): String {
        val transactions = facts.optJSONArray("transactions") ?: JSONArray()
        val found = count(facts, "foundCount")
        val query = facts.optString("query")
        if (transactions.length() == 0) {
            return "I found no transactions matching \"$query\"."
        }
        val parts = (0 until transactions.length()).map { i ->
            val t = transactions.getJSONObject(i)
            "${t.optString("date")} — ${t.optString("comment").ifBlank { SpendAggregator.NO_COMMENT_LABEL }}: ${money(t, "amount")} $currency"
        }
        val totalLine = facts.optString("totalMatched").takeIf { it.isNotBlank() }?.let {
            "\nTotal spent matching \"$query\": $it $currency."
        } ?: ""
        return "Found $found transactions matching \"$query\". Showing ${transactions.length()}:\n" +
            parts.joinToString("\n") + totalLine
    }

    private fun income(facts: JSONObject, currency: String): String {
        val total = money(facts, "totalIncome")
        val entries = count(facts, "incomeCount")
        return "Between ${facts.optString("from")} and ${facts.optString("to")} you received " +
            "$total $currency across $entries income entries."
    }

    private fun goals(facts: JSONObject, currency: String): String {
        val goals = facts.optJSONArray("goals") ?: JSONArray()
        if (goals.length() == 0) return "You have no savings goals yet."
        val parts = (0 until goals.length()).map { i ->
            val g = goals.getJSONObject(i)
            val eta = g.optDoubleOrNull("etaMonths")
            val etaText = if (eta != null && eta > 0) ", about ${formatNumber(eta)} months to go at the current pace" else ""
            "${g.optString("name")}: ${money(g, "current")} of ${money(g, "target")} $currency saved$etaText"
        }
        val savingsText = facts.optDoubleOrNull("monthlySavings")?.let {
            " Your net saving over the last 30 days is ${formatNumber(it)} $currency."
        } ?: ""
        return "Your savings goals: " + parts.joinToString("; ") + "." + savingsText
    }

    private fun recurring(facts: JSONObject, currency: String): String {
        val templates = facts.optJSONArray("templates") ?: JSONArray()
        val detected = facts.optJSONArray("detected") ?: JSONArray()
        if (templates.length() == 0 && detected.length() == 0) {
            return "No recurring payments found."
        }
        val templateText = if (templates.length() > 0) {
            (0 until templates.length()).joinToString(", ") { i ->
                val t = templates.getJSONObject(i)
                "${t.optString("comment")} ${money(t, "amount")} $currency on day ${count(t, "dayOfMonth")}"
            }
        } else {
            "none set up"
        }
        val detectedText = if (detected.length() > 0) {
            " Possible repeats in your history: " + (0 until detected.length()).joinToString(", ") { i ->
                val d = detected.getJSONObject(i)
                "${d.optString("comment")} about ${money(d, "amount")} $currency (${count(d, "count")} times)"
            } + "."
        } else {
            ""
        }
        return "Your recurring payments: $templateText.$detectedText"
    }

    private fun whatIf(facts: JSONObject, currency: String): String {
        val categoryLabel = facts.optString("category")
        val category = if (categoryLabel == "ALL" || categoryLabel.isBlank()) {
            "all spending"
        } else {
            categoryLabel.lowercase()
        }
        val cut = formatNumber(facts.optDoubleOrNull("cutPercent") ?: 0.0)
        val goalText = if (facts.has("goalName")) {
            val etaNow = facts.optDoubleOrNull("etaMonthsNow")
            val etaWithCut = facts.optDoubleOrNull("etaMonthsWithCut")
            when {
                etaWithCut != null && etaNow != null ->
                    " For your goal ${facts.optString("goalName")} " +
                        "(${money(facts, "goalRemaining")} $currency to go), that moves the ETA " +
                        "from ${formatNumber(etaNow)} months to ${formatNumber(etaWithCut)} months."
                etaWithCut != null ->
                    " For your goal ${facts.optString("goalName")} " +
                        "(${money(facts, "goalRemaining")} $currency to go), at the higher saving " +
                        "rate you would finish it in about ${formatNumber(etaWithCut)} months."
                else -> ""
            }
        } else {
            ""
        }
        return "If you cut $category by $cut%, you would save about ${money(facts, "savingFromCut")} $currency " +
            "a month (you spent ${money(facts, "windowSpend")} $currency on it in the last 30 days). " +
            "Monthly savings would rise from ${money(facts, "monthlySavings")} $currency to " +
            "${money(facts, "monthlySavingsWithCut")} $currency.$goalText"
    }

    private fun forecast(facts: JSONObject, currency: String): String {
        val projected = money(facts, "projectedTotal")
        val low = money(facts, "projectedLow")
        val high = money(facts, "projectedHigh")
        val spent = money(facts, "spentSoFar")
        val daily = money(facts, "dailyAverage")
        val base = "You have spent $spent $currency so far, averaging $daily $currency per day " +
            "(${count(facts, "daysElapsed")} days in, ${count(facts, "daysRemaining")} to go). " +
            "Projected end-of-period spend is about $projected $currency, likely between " +
            "$low $currency and $high $currency (confidence: ${facts.optString("confidence")}). " +
            "The recent trend is ${facts.optString("trend")}."
        val paydayText = if (facts.has("nextPayday")) {
            " Your next payday is ${facts.optString("nextPayday")} " +
                "(in ${count(facts, "daysToPayday")} days); at the current pace you would spend " +
                "about ${money(facts, "expectedSpendByPayday")} $currency by then."
        } else {
            ""
        }
        return base + paydayText
    }

    private fun comparePeriods(facts: JSONObject, currency: String): String {
        val current = money(facts, "currentTotal")
        val previous = money(facts, "previousTotal")
        val percent = facts.optDoubleOrNull("percentChange")
        val changeText = when {
            previous == "0.00" -> "There was no spending in the previous period to compare against."
            percent == null -> "The change could not be calculated."
            percent > 0 -> "That is ${formatNumber(percent)}% more than the previous period."
            percent < 0 -> "That is ${formatNumber(-percent)}% less than the previous period."
            else -> "That is the same as the previous period."
        }
        return "Spending was $previous $currency in the previous period (${facts.optString("previousFrom")} to " +
            "${facts.optString("previousTo")}) and $current $currency in the current period " +
            "(${facts.optString("from")} to ${facts.optString("to")}). $changeText"
    }

    private fun periodList(facts: JSONObject, currency: String): String {
        val periods = facts.optJSONArray("periods") ?: JSONArray()
        if (periods.length() == 0) return "No past budget periods are recorded."
        val parts = (0 until periods.length()).map { i ->
            val p = periods.getJSONObject(i)
            "${p.optString("start")} budget ${money(p, "budget")} $currency, spent ${money(p, "spent")} $currency"
        }
        return "Your recorded budget periods: " + parts.joinToString("; ") + "."
    }

    private fun categoryDelta(facts: JSONObject, currency: String): String {
        val category = facts.optString("category")
        val current = money(facts, "currentTotal")
        val previous = money(facts, "previousTotal")
        val percent = facts.optDoubleOrNull("percentChange")
            ?: return "$category spending is $current $currency in the selected period, " +
                "with no spending in the previous period."
        val direction = when {
            percent > 0 -> "up"
            percent < 0 -> "down"
            else -> "unchanged"
        }
        return "$category spending is $direction ${formatNumber(abs(percent))}% versus the previous period " +
            "($previous $currency then, $current $currency now)."
    }

    private fun trend(facts: JSONObject, currency: String): String {
        val average = money(facts, "averageDaily")
        return "Daily spending averaged $average $currency between ${facts.optString("from")} and " +
            "${facts.optString("to")} (${count(facts, "pointCount")} days with spending). " +
            "The trend is ${facts.optString("rate")}."
    }

    // ── helpers ──────────────────────────────────────────────────────────────────────
    private fun JSONObject.optDoubleOrNull(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        optString(key, "").trim().toDoubleOrNull()?.let { if (it.isFinite()) return it }
        return optDouble(key, Double.NaN).takeIf { it.isFinite() }
    }

    private fun money(json: JSONObject, key: String): String {
        val parsed = json.optString(key, "").trim().toBigDecimalOrNull()
            ?: json.optDoubleOrNull(key)?.let { BigDecimal.valueOf(it) }
            ?: BigDecimal.ZERO
        return formatMoney(parsed)
    }

    private fun formatMoney(value: Double): String =
        BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toPlainString()

    private fun formatMoney(value: BigDecimal): String =
        value.setScale(2, RoundingMode.HALF_UP).toPlainString()

    private fun number(json: JSONObject, key: String): Double = json.optDoubleOrNull(key) ?: 0.0

    private fun count(json: JSONObject, key: String): Long =
        json.optDoubleOrNull(key)?.let { kotlin.math.round(it).toLong() } ?: 0L

    private fun formatNumber(value: Double): String {
        val rounded = BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP)
        return if (rounded.stripTrailingZeros().scale() <= 0) {
            rounded.setScale(0, RoundingMode.HALF_UP).toPlainString()
        } else {
            rounded.toPlainString()
        }
    }

    private fun dateRange(start: String, finish: String): String =
        if (start.isNotBlank() && finish.isNotBlank()) "$start to $finish" else "current period"
}

// Post-check for model prose (plan §6): the model may only rephrase facts it was given. If
// it emits any number that is not in the FactSheet (within rounding), or attaches a number
// to the wrong labelled field (budget vs spent vs daily remaining, ...), the whole answer
// is discarded and the turn ends Unavailable (pure-AI chat: no template substitute).
//
// This proves numbers exist AND that headline money fields and named category/merchant/
// account totals are not swapped. It cannot prove prose claims without numbers (names,
// advice) — the prompt forbids inventing those, and any failed check drops the turn.
object NumberGuard {

    // Optional leading minus only when not part of an ISO date: in "2026-08-01" the minus
    // is preceded by a digit and must not turn "08" into -8.
    private val NUMBER_TOKEN = Regex("""(?<![\dA-Za-z])-\s*\$?\s*\d[\d,]*(?:\.\d+)?|\d[\d,]*(?:\.\d+)?""")
    private val DATE_TOKEN = Regex("""(\d{4})-(\d{2})-(\d{2})""")

    // Label proximity: a number right after one of these words must equal the named fact
    // field (when present), not merely exist somewhere in the facts.
    private val LABEL_CHECKS: List<Pair<Regex, List<String>>> = listOf(
        Regex("""(?i)\b(?:daily budget|daily allowance)\b[^.\d]{0,25}?(-?\$?\s*\d[\d,]*(?:\.\d+)?)""") to
            listOf("dailyBudget"),
        Regex("""(?i)\bbudget\b[^.\d]{0,25}?(-?\$?\s*\d[\d,]*(?:\.\d+)?)""") to
            listOf("budget", "periodBudget"),
        Regex("""(?i)\btotal balance\b[^.\d]{0,25}?(-?\$?\s*\d[\d,]*(?:\.\d+)?)""") to
            listOf("totalBalance"),
        Regex("""(?i)\b(?:projected|forecast)(?:\s+\w+){0,3}?\s+(?:is|of|to|:)?\s*(-?\$?\s*\d[\d,]*(?:\.\d+)?)""") to
            listOf("projectedTotal", "forecastProjectedTotal"),
        Regex("""(?i)\b(?:spent|spending|you have spent)\b[^.\d]{0,25}?(-?\$?\s*\d[\d,]*(?:\.\d+)?)""") to
            listOf("spent", "totalSpent", "spentSoFar", "currentTotal", "periodSpent", "spentLast30Days"),
        Regex("""(?i)\b(?:remaining|left)\b[^.\d]{0,25}?(-?\$?\s*\d[\d,]*(?:\.\d+)?)""") to
            listOf("remaining", "periodRemaining"),
        Regex("""(?i)\b(?:income|earned|received)\b[^.\d]{0,25}?(-?\$?\s*\d[\d,]*(?:\.\d+)?)""") to
            listOf("totalIncome", "incomeLast30Days"),
        Regex("""(?i)\b(?:average daily|daily average|per day)\b[^.\d]{0,25}?(-?\$?\s*\d[\d,]*(?:\.\d+)?)""") to
            listOf("averageDaily", "dailyAverage"),
    )

    fun allowedNumbers(facts: JSONObject?, chart: ChartSpec?): Set<Double> {
        val allowed = linkedSetOf<Double>()
        fun collectNumber(value: Double) {
            if (value.isFinite()) allowed += value
        }
        fun collectString(s: String) {
            DATE_TOKEN.findAll(s).forEach { m ->
                m.groupValues.drop(1).forEach { part -> part.toDoubleOrNull()?.let(::collectNumber) }
            }
            // Plain numeric strings ("1234.50") are amounts stored as text.
            s.trim().toDoubleOrNull()?.let(::collectNumber)
        }
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> node.keys().forEach { key -> walk(node.opt(key)) }
                is JSONArray -> (0 until node.length()).forEach { walk(node.opt(it)) }
                is Number -> collectNumber(node.toDouble())
                is String -> collectString(node)
            }
        }
        facts?.let { walk(it) }
        chart?.let { spec ->
            spec.series.forEach { s -> s.values.forEach(::collectNumber) }
            spec.labels.forEach(::collectString)
        }
        return allowed
    }

    // Returns the text when every number in it is allowed, null when any number is invented.
    fun guardOrNull(modelText: String, facts: JSONObject?, chart: ChartSpec?): String? {
        val text = modelText.trim()
        if (text.isEmpty()) return null
        val allowed = allowedNumbers(facts, chart)
        if (!allAllowed(text, allowed)) return null
        if (!labelFieldsMatch(text, facts)) return null
        return text
    }

    // Like guardOrNull, but the allowed set is every number that appears in the source
    // text the model was given (the prompt). Used by the insight/pattern reports where
    // the prompt — not a FactSheet — is the ground truth: a number absent from the
    // prompt was invented and the report is rejected.
    fun guardAgainstSource(modelText: String, sourceText: String): String? {
        val text = modelText.trim()
        if (text.isEmpty()) return null
        val allowed = linkedSetOf<Double>()
        NUMBER_TOKEN.findAll(sourceText).forEach { match ->
            parseToken(match.value)?.let { parsed ->
                if (parsed.isFinite()) allowed += parsed
            }
        }
        return if (allAllowed(text, allowed)) text else null
    }

    fun allAllowed(text: String, allowed: Set<Double>): Boolean {
        return NUMBER_TOKEN.findAll(text).all { match ->
            val parsed = parseToken(match.value) ?: return false
            allowed.any { candidate -> matches(parsed, candidate) }
        }
    }

    // A number attached to a known field label must match that field's value.
    fun labelFieldsMatch(text: String, facts: JSONObject?): Boolean {
        if (facts == null) return true
        val valuesByKey = mutableMapOf<String, Double>()
        facts.keys().forEach { key ->
            val v = facts.doubleOrNull(key)
            if (v != null) valuesByKey[key] = v
        }
        // The nested DB context pack carries period/last-30d totals under its own keys;
        // merge one level so "you spent <last30 total>" is judged against those fields
        // too instead of only the headline spent figure.
        facts.optJSONObject("context")?.let { context ->
            context.keys().forEach { key ->
                val v = context.doubleOrNull(key)
                if (v != null && key !in valuesByKey) valuesByKey[key] = v
            }
        }
        val headlineOk = LABEL_CHECKS.all { (regex, keys) ->
            val permitted = keys.mapNotNull { valuesByKey[it] }
            permitted.isEmpty() || regex.findAll(text).all { match ->
                // "daily budget is 100" must not also be judged against the plain
                // budget field; the daily-budget check above already covers it.
                val skip = keys == listOf("budget", "periodBudget") && DAILY_PREFIX.containsMatchIn(
                    text.substring(maxOf(0, match.range.first - 12), match.range.first)
                )
                if (skip) {
                    true
                } else {
                    val parsed = match.groupValues.getOrNull(1)?.let(::parseToken)
                    parsed != null && permitted.any { matches(parsed, it) }
                }
            }
        }
        return headlineOk && namedEntriesMatch(text, facts)
    }

    // A number right after a category/merchant/account name must be THAT entry's
    // total/balance — not merely a number that exists somewhere else in the facts
    // ("Food was 250" must not pass because an unrelated 250 exists in recent txns).
    private fun namedEntriesMatch(text: String, facts: JSONObject): Boolean {
        val entries = mutableListOf<Pair<String, Double>>()
        fun collectFromArray(array: org.json.JSONArray?, valueKey: String) {
            if (array == null) return
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                val value = obj.doubleOrNull(valueKey) ?: continue
                if (name.length >= 3) entries.add(name to value)
            }
        }
        collectFromArray(facts.optJSONArray("categories"), "total")
        collectFromArray(facts.optJSONArray("merchants"), "total")
        collectFromArray(facts.optJSONArray("accounts"), "balance")
        facts.optJSONObject("context")?.let { context ->
            collectFromArray(context.optJSONArray("topCategories"), "total")
            collectFromArray(context.optJSONArray("topMerchants"), "total")
            collectFromArray(context.optJSONArray("accounts"), "balance")
        }
        return entries.all { (name, expected) ->
            val regex = Regex(
                """(?i)\b${Regex.escape(name)}\b[^.\d]{0,20}?(-?\$?\s*\d[\d,]*(?:\.\d+)?)""",
            )
            regex.findAll(text).all { match ->
                val parsed = match.groupValues.getOrNull(1)?.let(::parseToken)
                parsed != null && matches(parsed, expected)
            }
        }
    }

    private val DAILY_PREFIX = Regex("""(?i)\bdaily\s*$""")

    // The longest prefix made of complete, individually validated sentences. Used for
    // streaming: the unverified tail (possibly a half-typed number, possibly an invented
    // one) is held back until it is finished and passes the same checks as final text.
    // A '.' between two digits (600.00) is a decimal point, not a sentence end.
    fun validatedPrefix(text: String, facts: JSONObject?, chart: ChartSpec?): String {
        val sentences = mutableListOf<String>()
        var start = 0
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val isTerminator = c == '\n' ||
                ((c == '.' || c == '!' || c == '?') &&
                    (i + 1 >= text.length || text[i + 1] == '\n' || text[i + 1] == ' ') &&
                    !(c == '.' && i > 0 && text[i - 1].isDigit() &&
                        i + 1 < text.length && text[i + 1].isDigit()))
            if (isTerminator) {
                val sentence = text.substring(start, i + 1).trim()
                if (sentence.isEmpty() || guardOrNull(sentence, facts, chart) == null) break
                sentences += sentence
                start = i + 1
                while (start < text.length && text[start] == ' ') start++
                i = start
            } else {
                i++
            }
        }
        return sentences.joinToString(" ")
    }

    private fun JSONObject.doubleOrNull(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        optString(key, "").trim().toDoubleOrNull()?.let { if (it.isFinite()) return it }
        return optDouble(key, Double.NaN).takeIf { it.isFinite() }
    }

    private fun parseToken(raw: String): Double? =
        raw.replace("$", "").replace(" ", "").replace(",", "").toDoubleOrNull()

    // Sign-sensitive and rounding-only: allows a model that rounds the fact for display
    // (1000.4 -> "1000"), never a different or sign-flipped amount (1000 -> "999"/"-1000").
    private fun matches(parsed: Double, candidate: Double): Boolean {
        val diff = abs(parsed - candidate)
        val tolerance = maxOf(0.51, abs(candidate) * 0.0005)
        return diff <= tolerance
    }
}
