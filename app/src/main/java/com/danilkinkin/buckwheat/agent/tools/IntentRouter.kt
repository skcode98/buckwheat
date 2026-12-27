package com.danilkinkin.buckwheat.agent.tools

import com.danilkinkin.buckwheat.data.categories.SpendCategory
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

// Deterministic intent router (plan §7): keyword/slot matching first, never the model.
// A date range invented by a language model is never trusted; slots are only ever parsed
// from explicit relative phrases ("last month", "last 7 days", ...).
enum class AgentIntent {
    BUDGET_STATUS,
    SPEND_SUMMARY,
    CATEGORY_BREAKDOWN,
    DAILY_SERIES,
    TOP_MERCHANTS,
    TRANSACTION_SEARCH,
    INCOME,
    GOALS,
    RECURRING,
    FORECAST,
    COMPARE_PERIODS,
    PERIOD_LIST,
    TREND,
    ADD_TRANSACTION,
    DELETE_LAST,
    CATEGORY_DELTA,
    WHAT_IF,
    BIGGEST_EXPENSE,
    YEAR_REVIEW,
    ACCOUNT_BALANCE,
    GENERAL,
}

data class RoutedIntent(
    val intent: AgentIntent,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val query: String? = null,
    val category: SpendCategory? = null,
    val limit: Int = 10,
    // Write-action draft slots (ADD_TRANSACTION): parsed from the user's own words only;
    // nothing is written until the user confirms the editable card in chat.
    val amount: BigDecimal? = null,
    val isIncome: Boolean = false,
    // Scenario slot (WHAT_IF): percent cut/reduction the user asked about.
    val percent: Double? = null,
)

object IntentRouter {

    private val LAST_N_DAYS = Regex("""last\s+(\d+)\s+days?""")

    // Parses a model classification reply into an intent (plan §7 hybrid fallback).
    // Strict: the whole reply (trimmed, punctuation-stripped) must be exactly one
    // read-only intent key. Prose replies, negations ("not BUDGET_STATUS, it's X"),
    // multi-key replies and write intents are all rejected — enum-order guessing
    // previously turned "not BUDGET_STATUS" into BUDGET_STATUS.
    fun parseIntentKey(reply: String): AgentIntent? {
        val candidate = reply.trim().uppercase().trim('.', '!', '?', '"', '\'', '`')
        if (candidate.isEmpty() || candidate.contains('\n') || candidate.contains(' ')) return null
        return AgentIntent.entries.firstOrNull { it.name == candidate }
            ?.takeIf { it !in NON_CLASSIFIABLE_INTENTS }
    }

    private val NON_CLASSIFIABLE_INTENTS = setOf(
        AgentIntent.GENERAL,
        AgentIntent.ADD_TRANSACTION,
        AgentIntent.DELETE_LAST,
    )

    fun route(question: String, today: LocalDate = LocalDate.now()): RoutedIntent {
        val lower = question.lowercase()
        val (from, to) = dateSlots(lower, today)
        val category = categorySlot(lower)
        val query = searchQuery(question)
        val merchantQuery = merchantSpendQuery(question)
        val draft = parseAddTransaction(lower)
        val whatIfPercent = parseWhatIfPercent(lower)

        val intent = when {
            draft != null -> AgentIntent.ADD_TRANSACTION

            isDeleteLastRequest(lower) -> AgentIntent.DELETE_LAST

            whatIfPercent != null -> AgentIntent.WHAT_IF

            containsAny(lower, "forecast", "predict", "project", "will i", "run out", "end of the month", "end of month") ->
                AgentIntent.FORECAST

            containsAny(lower, "compare", "versus", " vs", "previous period", "last period", "than last") ->
                AgentIntent.COMPARE_PERIODS

            category != null && containsAny(
                lower, "why", "higher", "more than", "increase", "increased", "went up", "gone up",
            ) ->
                AgentIntent.CATEGORY_DELTA

            containsAny(lower, "trend", "increasing", "decreasing", "going up", "going down", "spending more", "spending less") ->
                AgentIntent.TREND

            containsAny(lower, "year in review", "year review", "review of my year", "spending year", "year summary") ->
                AgentIntent.YEAR_REVIEW

            // Balance asks win over savings/search phrasing ("savings account balance",
            // "show me my balance"); superlatives win over the generic budget branch.
            containsAny(
                lower, "account balance", "my balance", "wallet balance", "total balance",
                "balance in my", "how much money do i have",
            ) ->
                AgentIntent.ACCOUNT_BALANCE

            containsAny(
                lower, "biggest", "largest purchase", "largest expense", "largest spend",
                "most expensive", "highest expense", "highest spend",
            ) ->
                AgentIntent.BIGGEST_EXPENSE

            containsAny(lower, "recurring", "subscription", "every month", "regular payment") ->
                AgentIntent.RECURRING

            containsAny(lower, "goal", "savings", "save for", "saving for") ->
                AgentIntent.GOALS

            containsAny(lower, "income", "earned", "salary", "money in", "came in") ->
                AgentIntent.INCOME

            containsAny(lower, "merchant", "which shop", "which store", "where do i spend", "top shop", "favorite shop") ->
                AgentIntent.TOP_MERCHANTS

            // "how much did I spend at/on Amazon?" is a merchant search, not a category
            // breakdown — unless the words name the category itself ("spend on food").
            merchantQuery != null &&
                (category == null || merchantQuery.lowercase() != category.name.lowercase()) ->
                AgentIntent.TRANSACTION_SEARCH

            category != null && containsAny(lower, "categor", "breakdown", "by category", "spend on") ->
                AgentIntent.CATEGORY_BREAKDOWN

            containsAny(lower, "per day", "each day", "daily", "chart", "graph") ->
                AgentIntent.DAILY_SERIES

            lower.contains("categor") || lower.contains("breakdown") ||
                containsAny(
                    lower, "where did my money", "where is my money", "what did i spend on",
                    "spending breakdown",
                ) ->
                AgentIntent.CATEGORY_BREAKDOWN

            merchantQuery != null -> AgentIntent.TRANSACTION_SEARCH

            containsAny(lower, "search", "find", "show me", "list transactions", "transactions for", "transactions about") ->
                AgentIntent.TRANSACTION_SEARCH

            containsAny(lower, "budget", "left to spend", "how much left", "remaining") ->
                AgentIntent.BUDGET_STATUS

            containsAny(lower, "periods", "past months", "history", "previous months") ->
                AgentIntent.PERIOD_LIST

            // Bare "spend" last on purpose: merchant/category/"left to spend" branches
            // above already claimed their questions. Catches "yesterday spend", whose
            // date slot must not fall through to GENERAL (today's budget facts).
            containsAny(lower, "summary", "total", "how much have i spent", "how much did i spend", "spent", "spend") ->
                AgentIntent.SPEND_SUMMARY

            else -> AgentIntent.GENERAL
        }

        return RoutedIntent(
            intent = intent,
            from = from,
            to = to,
            query = draft?.comment ?: merchantQuery ?: query,
            category = draft?.category ?: category,
            amount = draft?.amount,
            isIncome = draft?.isIncome ?: false,
            percent = whatIfPercent,
        )
    }

    internal data class AddDraft(
        val amount: BigDecimal,
        val comment: String,
        val category: SpendCategory?,
        val isIncome: Boolean,
    )

    private val ADD_TRANSACTION_REGEX = Regex(
        """^(?:please\s+)?add\s+(?:an?\s+)?(expense|spending|income)?\s*[\$₹]?\s*(\d[\d.,]*)\s*(.*)$"""
    )

    // Locale-tolerant money parse shared by chat drafts and their confirm card:
    // thousands groups ("1,500", "1,234.56") strip commas; a single decimal comma
    // ("12,50") becomes a decimal point. The old replace(',', '.') turned 1,500
    // into 1.5 — a 100x wrong draft.
    internal fun parseMoneyAmount(raw: String): BigDecimal? {
        var s = raw.trim().trimStart('₹', '$', '€', '£').trim().replace(" ", "")
        if (s.isEmpty()) return null
        val normalized = when {
            Regex("""\d{1,3}(,\d{3})+(\.\d+)?""").matches(s) -> s.replace(",", "")
            s.count { it == ',' } == 1 && !s.contains('.') -> {
                val fraction = s.substringAfter(',')
                if (fraction.length in 1..2) s.replace(',', '.') else s.replace(",", "")
            }
            else -> s.replace(",", "")
        }
        return normalized.toBigDecimalOrNull()
    }

    // "add 250 groceries yesterday" / "add expense 500 taxi today" / "add income 1000 salary".
    // Amount must be explicit in the user's words; no amount -> no draft (falls through to Q&A).
    internal fun parseAddTransaction(lower: String): AddDraft? {
        val match = ADD_TRANSACTION_REGEX.find(lower.trim()) ?: return null
        val amount = parseMoneyAmount(match.groupValues[2]) ?: return null
        if (amount <= BigDecimal.ZERO) return null
        val comment = match.groupValues[3]
            .replace(Regex("""\b(yesterday|today|tonight|last night|this morning)\b"""), " ")
            .replace(Regex("""^\s*(for|on|at)\s+"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim().trim('.', '?')
        // Income only from the explicit group or the comment itself ("add 500 salary") —
        // not from incidental words elsewhere in the sentence. The draft card also
        // exposes an Expense/Income toggle so the user can always correct this.
        val isIncome = match.groupValues[1] == "income" ||
            containsAny(comment, "salary", "received", "earned")
        return AddDraft(
            amount = amount,
            comment = comment.ifBlank { "transaction" },
            category = categorySlot(comment) ?: categorySlot(lower).takeIf { !isIncome },
            isIncome = isIncome,
        )
    }

    private val PERCENT_REGEX = Regex("""(\d+(?:[.,]\d+)?)\s*(%|percent)""")

    // "what if I cut food by 10%" / "if I spend 20 percent less on transport".
    fun parseWhatIfPercent(lower: String): Double? {
        val isScenario = lower.contains("what if") ||
            (containsAny(lower, "cut", "reduce", "less on", "spend less") && PERCENT_REGEX.containsMatchIn(lower))
        if (!isScenario) return null
        val pct = PERCENT_REGEX.find(lower)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
        return pct?.takeIf { it in 0.0..100.0 }
    }

    // Explicit relative date phrases only. Returns nulls when the question carries no slot,
    // letting the orchestrator fall back to the current budget period.
    fun dateSlots(lower: String, today: LocalDate): Pair<LocalDate?, LocalDate?> {
        LAST_N_DAYS.find(lower)?.let { match ->
            val n = match.groupValues[1].toLongOrNull()?.coerceIn(1, 366) ?: 7
            return (today.minusDays(n - 1)) to today
        }
        monthNameSlot(lower, today)?.let { return it }
        return when {
            lower.contains("last month") -> {
                val last = YearMonth.from(today).minusMonths(1)
                last.atDay(1) to last.atEndOfMonth()
            }
            lower.contains("this month") ->
                today.withDayOfMonth(1) to today
            lower.contains("yesterday") ->
                today.minusDays(1) to today.minusDays(1)
            lower.contains("this week") || lower.contains("last 7 days") ->
                today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) to today
            lower.contains("today") ->
                today to today
            else -> null to null
        }
    }

    // "in november", "spending in march" -> that calendar month (most recent occurrence
    // not after today). "may" only counts after "in" (it is also a modal verb).
    private val MONTH_NAME_PATTERNS: List<Pair<Int, Regex>> = listOf(
        1 to Regex("""(?i)\b(january|jan)\b"""),
        2 to Regex("""(?i)\b(february|feb)\b"""),
        3 to Regex("""(?i)\b(march|mar)\b"""),
        4 to Regex("""(?i)\b(april|apr)\b"""),
        5 to Regex("""(?i)\bin\s+may\b"""),
        6 to Regex("""(?i)\b(june|jun)\b"""),
        7 to Regex("""(?i)\b(july|jul)\b"""),
        8 to Regex("""(?i)\b(august|aug)\b"""),
        9 to Regex("""(?i)\b(september|sept|sep)\b"""),
        10 to Regex("""(?i)\b(october|oct)\b"""),
        11 to Regex("""(?i)\b(november|nov)\b"""),
        12 to Regex("""(?i)\b(december|dec)\b"""),
    )

    private fun monthNameSlot(lower: String, today: LocalDate): Pair<LocalDate, LocalDate>? {
        val month = MONTH_NAME_PATTERNS.firstOrNull { (_, regex) -> regex.containsMatchIn(lower) }
            ?.first ?: return null
        var candidate = YearMonth.of(today.year, month)
        if (candidate.atDay(1).isAfter(today)) candidate = candidate.minusYears(1)
        return candidate.atDay(1) to minOf(candidate.atEndOfMonth(), today)
    }

    // Word-boundary keyword match: substring matching made "currently" hit BILLS
    // ("rent"), "label" hit HEALTH ("lab") and "team" hit FOOD ("tea"). Earliest
    // match in the text wins; ties go to the longest keyword ("phone bill" > "bill").
    private fun categorySlot(lower: String): SpendCategory? {
        var best: SpendCategory? = null
        var bestIndex = Int.MAX_VALUE
        var bestLength = -1
        for (category in SpendCategory.entries) {
            for (keyword in category.keywords) {
                val kw = keyword.lowercase()
                val match = Regex("""\b${Regex.escape(kw)}\b""").find(lower) ?: continue
                if (match.range.first < bestIndex ||
                    (match.range.first == bestIndex && kw.length > bestLength)
                ) {
                    best = category
                    bestIndex = match.range.first
                    bestLength = kw.length
                }
            }
        }
        return best
    }

    // Crude but deterministic search-phrase extraction: "search transactions for coffee"
    // -> "coffee". Returns null when there is no explicit for/about/matching phrase.
    private fun searchQuery(question: String): String? {
        val match = Regex(
            """^(?:please\s+)?(?:search|find|show(?:\s+me)?|list|get)\b[^?.]*?\b(?:for|about|matching)\s+(.+?)\??$""",
            RegexOption.IGNORE_CASE,
        ).find(question.trim()) ?: return null
        return match.groupValues[1].trim().trim('.', '?').takeIf { it.isNotEmpty() }
    }

    // "how much did I spend at Amazon?" / "spent on coffee shops this month" -> "Amazon".
    // The captured tail is cleaned of trailing time phrases (dateSlots owns the range);
    // generic objects ("it", "this") are rejected so ordinary total questions keep
    // their SPEND_SUMMARY route.
    private val MERCHANT_SPEND_REGEX = Regex(
        """(?i)\b(?:spend|spent|paid|pay)\b[^?.]*?\b(?:at|on)\s+([A-Za-z0-9][A-Za-z0-9 .'_-]{0,40})""",
    )
    // Typo-tolerant fallback: "how much spenf on panipuri" — the spend verb is
    // misspelled, but "how much … on X" still names a merchant search target.
    private val HOW_MUCH_ON_REGEX = Regex(
        """(?i)\bhow much\b[^?.]*?\b(?:at|on)\s+([A-Za-z0-9][A-Za-z0-9 .'_-]{0,40})""",
    )
    private val MERCHANT_STOPWORDS = setOf("it", "this", "that", "all", "everything", "them")

    internal fun merchantSpendQuery(question: String): String? {
        val captured = MERCHANT_SPEND_REGEX.find(question)?.groupValues?.get(1)
            ?: HOW_MUCH_ON_REGEX.find(question)?.groupValues?.get(1) ?: return null
        val cleaned = captured
            .substringBefore(" this ")
            .substringBefore(" last ")
            .substringBefore(" today")
            .substringBefore(" yesterday")
            .substringBefore(" in total")
            .trim()
            .trim('.', '?', '!', ',')
            .replace(Regex("\\s+"), " ")
        if (cleaned.length < 2) return null
        if (cleaned.lowercase() in MERCHANT_STOPWORDS) return null
        return cleaned
    }

    // Greetings / small talk short turns ("hi", "hey", "hello!", "thanks", "are you
    // sure"). These must NOT route to finance tools or the intent classifier: the
    // model answers conversationally with no facts (and therefore no numbers).
    internal fun isConversational(lower: String): Boolean {
        val text = lower.trim().lowercase().trimEnd('.', '!', '?')
        if (text.length > 48) return false
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size > 6) return false
        if (CONVERSATIONAL_REGEX.matches(text)) return true
        // "hi there", "hello good morning", "hey bro": first token is a greeting and
        // the turn carries no finance vocabulary.
        val first = words.firstOrNull()?.trim(',', '.', '!', '?') ?: return false
        if (first !in GREETING_FIRST_TOKENS) return false
        return FINANCE_WORDS.none { word -> words.any { it.trim(',', '.', '!', '?') == word } }
    }

    private val GREETING_FIRST_TOKENS = setOf(
        "hi", "hii", "hiii", "hey", "heyy", "hello", "helloo", "hola", "namaste", "yo",
    )
    private val FINANCE_WORDS = setOf(
        "spend", "spent", "spending", "money", "balance", "budget", "expense",
        "income", "salary", "account", "price", "cost", "much", "kitna",
    )

    private val CONVERSATIONAL_REGEX = Regex(
        """^(hi+|hii+|hello|helloo+|hey+|hola|namaste|yo|good (morning|afternoon|evening)|thanks|thank you|thankss*|ok|okay|okayy*|are you sure|sure|yes|no|great|nice|cool|bye|goodbye)[\s.!]*$""",
    )

    private fun containsAny(text: String, vararg needles: String): Boolean =
        needles.any { text.contains(it) }

    // "delete last spend" / "remove the last transaction": intercepted by ChatViewModel,
    // which deletes the most recent spend (with undo) instead of routing to tools.
    internal fun isDeleteLastRequest(lower: String): Boolean = containsAny(
        lower,
        "delete last", "delete the last", "remove last", "remove the last",
        "delete that spend", "delete that transaction",
    )
}
