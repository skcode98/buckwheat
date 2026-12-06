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
            "$total $currency across $count transactions, an average of $average $currency each."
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
        return "Found $found transactions matching \"$query\". Showing ${transactions.length()}:\n" +
            parts.joinToString("\n")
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
            "${g.optString("name")}: ${money(g, "current")} of ${money(g, "target")} $currency saved ($etaText)"
                .replace("  ", " ")
                .replace(" (,", " (")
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

    private fun forecast(facts: JSONObject, currency: String): String {
        val projected = money(facts, "projectedTotal")
        val low = money(facts, "projectedLow")
        val high = money(facts, "projectedHigh")
        val spent = money(facts, "spentSoFar")
        val daily = money(facts, "dailyAverage")
        return "You have spent $spent $currency so far, averaging $daily $currency per day " +
            "(${count(facts, "daysElapsed")} days in, ${count(facts, "daysRemaining")} to go). " +
            "Projected end-of-period spend is about $projected $currency, likely between " +
            "$low $currency and $high $currency (confidence: ${facts.optString("confidence")}). " +
            "The recent trend is ${facts.optString("trend")}."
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

    private fun trend(facts: JSONObject, currency: String): String {
        val average = money(facts, "averageDaily")
        return "Daily spending averaged $average $currency between ${facts.optString("from")} and " +
            "${facts.optString("to")} (${count(facts, "pointCount")} days with spending). " +
            "The trend is ${facts.optString("rate")}."
    }

    // ── helpers ──────────────────────────────────────────────────────────────────────
    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (has(key) && !isNull(key)) optDouble(key, Double.NaN).takeIf { it.isFinite() } else null

    private fun money(json: JSONObject, key: String): String =
        formatMoney(json.optDoubleOrNull(key) ?: 0.0)

    private fun formatMoney(value: Double): String =
        BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toPlainString()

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
// it emits any number that is not in the FactSheet (within rounding tolerance), the whole
// answer is discarded and the chat shows the deterministic template instead.
object NumberGuard {

    // No leading minus: hyphens inside ISO dates (2026-08-01) must not be read as
    // negative numbers. Sign-insensitive matching below handles "-5%" style text.
    private val NUMBER_TOKEN = Regex("""\d[\d,]*(?:\.\d+)?""")
    private val DATE_TOKEN = Regex("""(\d{4})-(\d{2})-(\d{2})""")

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
        return if (allAllowed(text, allowed)) text else null
    }

    fun allAllowed(text: String, allowed: Set<Double>): Boolean {
        return NUMBER_TOKEN.findAll(text).all { match ->
            val parsed = match.value.replace(",", "").toDoubleOrNull() ?: return false
            allowed.any { candidate -> matches(parsed, candidate) }
        }
    }

    private fun matches(parsed: Double, candidate: Double): Boolean {
        val diff = abs(parsed - candidate)
        val tolerance = maxOf(1.0, abs(candidate) * 0.01)
        val signInsensitiveDiff = abs(abs(parsed) - abs(candidate))
        return diff <= tolerance || signInsensitiveDiff <= tolerance
    }
}
