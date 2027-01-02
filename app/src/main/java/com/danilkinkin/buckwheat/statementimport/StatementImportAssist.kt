package com.danilkinkin.buckwheat.statementimport

import com.danilkinkin.buckwheat.parser.ColumnMapping
import com.danilkinkin.buckwheat.parser.StatementDateOrder
import java.math.BigDecimal
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

data class CsvTemplateMatch(
    val templateName: String,
    val confidence: Double,
    val mapping: ColumnMapping,
    val unmatchedHeaders: List<String>,
)

/**
 * Built-in header templates for common statement layouts. Only column names are
 * interpreted locally; no bank data leaves the device and no template files are loaded.
 */
object CsvImportTemplates {
    private data class Template(
        val name: String,
        val required: Map<String, List<String>>,
        val optional: Map<String, List<String>> = emptyMap(),
    )

    private val aliases = mapOf(
        "date" to listOf("date", "transaction date", "txn date", "posted date", "value date", "booking date", "date posted"),
        "description" to listOf("description", "details", "narration", "particulars", "remarks", "merchant", "payee", "transaction details"),
        "amount" to listOf("amount", "transaction amount", "value", "amount inr"),
        "debit" to listOf("debit", "withdrawal", "withdrawals", "paid out", "money out", "dr"),
        "credit" to listOf("credit", "deposit", "deposits", "paid in", "money in", "cr"),
        "type" to listOf("type", "transaction type", "dr cr", "drcr"),
        "balance" to listOf("balance", "running balance", "closing balance", "available balance"),
    )

    private val templates = listOf(
        Template(
            name = "signed_amount",
            required = mapOf("date" to aliases.getValue("date"), "description" to aliases.getValue("description"), "amount" to aliases.getValue("amount")),
            optional = mapOf("type" to aliases.getValue("type"), "balance" to aliases.getValue("balance")),
        ),
        Template(
            name = "debit_credit",
            required = mapOf("date" to aliases.getValue("date"), "description" to aliases.getValue("description"), "debit" to aliases.getValue("debit"), "credit" to aliases.getValue("credit")),
            optional = mapOf("balance" to aliases.getValue("balance")),
        ),
        Template(
            name = "debit_credit_minimal",
            required = mapOf("date" to aliases.getValue("date"), "debit" to aliases.getValue("debit"), "credit" to aliases.getValue("credit")),
            optional = mapOf("description" to aliases.getValue("description"), "balance" to aliases.getValue("balance")),
        ),
        Template(
            name = "minimal_signed",
            required = mapOf("date" to aliases.getValue("date"), "amount" to aliases.getValue("amount")),
            optional = mapOf("description" to aliases.getValue("description")),
        ),
    )

    fun normalizeHeader(value: String): String =
        value.trim().lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    fun match(headers: List<String>, headerRowIndex: Int = 0): CsvTemplateMatch? {
        val normalized = headers.map(::normalizeHeader)
        val best = templates.mapNotNull { template ->
            val indexMap = mapOf(
                "date" to "dateIndex",
                "description" to "descriptionIndex",
                "amount" to "amountIndex",
                "debit" to "debitIndex",
                "credit" to "creditIndex",
                "type" to "typeIndex",
                "balance" to "balanceIndex",
            )
            val indices = mutableMapOf<String, Int>()
            var matchedWeight = 0.0
            var totalWeight = 0.0
            var requiredMatched = 0
            (template.required.keys + template.optional.keys).distinct().forEach { field ->
                val names = aliases[field].orEmpty()
                val isRequired = field in template.required
                val weight = if (isRequired) 3.0 else 1.0
                totalWeight += weight
                val index = normalized.indexOfFirst { header -> names.any { alias -> header == alias || header.endsWith(" $alias") || header.startsWith("$alias ") } }
                if (index >= 0) {
                    indices[field] = index
                    matchedWeight += weight
                    if (isRequired) requiredMatched++
                }
            }
            if (requiredMatched != template.required.size) return@mapNotNull null
            val requiredWeight = template.required.keys.sumOf { if (indices.containsKey(it)) 1.0 else 0.0 }
            val optionalWeight = template.optional.keys.sumOf { if (indices.containsKey(it)) 1.0 else 0.0 }
            val totalFields = (template.required.size + template.optional.size).coerceAtLeast(1).toDouble()
            val matchedTotal = requiredWeight + optionalWeight
            val confidence = ((requiredWeight / template.required.size) * 0.7 +
                (matchedTotal / totalFields) * 0.3 +
                requiredWeight * 0.01).coerceIn(0.0, 1.0)
            val colMapping = ColumnMapping(
                headerRowIndex = headerRowIndex,
                dateIndex = indices["date"] ?: -1,
                descriptionIndex = indices["description"] ?: -1,
                amountIndex = indices["amount"] ?: -1,
                debitIndex = indices["debit"] ?: -1,
                creditIndex = indices["credit"] ?: -1,
                typeIndex = indices["type"] ?: -1,
                balanceIndex = indices["balance"] ?: -1,
                dateOrder = StatementDateOrder.AUTO,
            )
            if (!colMapping.isUsable) return@mapNotNull null
            val matchedIndices = indices.values.toSet()
            val unmatched = headers.filterIndexed { index, _ -> index !in matchedIndices }
            CsvTemplateMatch(template.name, confidence, colMapping, unmatched)
        }.maxWithOrNull(compareBy<CsvTemplateMatch> { it.confidence }.thenBy { it.mapping.amountIndex >= 0 || (it.mapping.debitIndex >= 0 && it.mapping.creditIndex >= 0) }.thenBy { -it.unmatchedHeaders.size })
        return best
    }
}

data class TransferPairingRow(
    val rowIndex: Int,
    val date: LocalDate,
    /** Negative for outflow, positive for inflow. */
    val signedAmount: BigDecimal,
    val currency: String,
    val accountHint: String = "",
    val reference: String = "",
    val linkedToDebt: Boolean = false,
)

data class TransferPairSuggestion(
    val outRowIndex: Int,
    val inRowIndex: Int,
    val score: Int,
    val sameReference: Boolean,
    val dateDistanceDays: Long,
)

data class TransferPairingResult(
    val suggestions: List<TransferPairSuggestion>,
    val ambiguousRowIndexes: Set<Int>,
)

/** Pure transfer-pair suggestion engine. It never merges rows; the user confirms pairs. */
object TransferPairing {
    fun suggest(rows: List<TransferPairingRow>, windowDays: Long = 3): TransferPairingResult {
        val outflows = rows.filter { it.signedAmount < BigDecimal.ZERO && !it.linkedToDebt }
        val inflows = rows.filter { it.signedAmount > BigDecimal.ZERO && !it.linkedToDebt }
        val allCandidates = mutableListOf<TransferPairSuggestion>()
        outflows.forEach { out ->
            inflows.forEach { inflow ->
                if (out.currency.trim().uppercase() != inflow.currency.trim().uppercase()) return@forEach
                if (out.signedAmount.negate().compareTo(inflow.signedAmount) != 0) return@forEach
                val days = abs(ChronoUnit.DAYS.between(out.date, inflow.date))
                if (days > windowDays) return@forEach
                val sameReference = out.reference.isNotBlank() &&
                    out.reference.trim().equals(inflow.reference.trim(), ignoreCase = true)
                val sameHint = out.accountHint.isNotBlank() && out.accountHint.trim().equals(inflow.accountHint.trim(), ignoreCase = true)
                val score = (10 - days.coerceAtMost(10L)).toInt() + if (sameReference) 5 else 0 - if (sameHint) 2 else 0
                allCandidates += TransferPairSuggestion(out.rowIndex, inflow.rowIndex, score, sameReference, days)
            }
        }
        val bestForOut = allCandidates.groupBy { it.outRowIndex }.mapValues { (_, list) ->
            val top = list.maxOf { it.score }
            list.filter { it.score == top }
        }
        val ambiguous = mutableSetOf<Int>()
        val chosen = mutableListOf<TransferPairSuggestion>()
        bestForOut.forEach { (outIndex, top) ->
            if (top.size > 1) {
                ambiguous += outIndex
                top.forEach { ambiguous += it.inRowIndex }
            } else if (top.size == 1) {
                chosen += top.single()
            }
        }
        val byInbound = chosen.groupBy { it.inRowIndex }
        val finalSuggestions = chosen.filter { suggestion ->
            val inbound = byInbound.getValue(suggestion.inRowIndex)
            if (inbound.size > 1) {
                ambiguous += suggestion.outRowIndex
                ambiguous += inbound.map { it.outRowIndex }
                false
            } else {
                true
            }
        }.sortedWith(compareBy({ it.dateDistanceDays }, { it.outRowIndex }))
        return TransferPairingResult(finalSuggestions, ambiguous)
    }
}

enum class ImportIssueCode {
    INVALID_DATE,
    INVALID_AMOUNT,
    SKIPPED_ROW,
    EXCLUDED_BY_USER,
    UNSUPPORTED_CURRENCY,
    AMBIGUOUS_TRANSFER,
    UNPAIRED_TRANSFER,
    DUPLICATE_CANDIDATE,
}

enum class ImportIssueSeverity { ERROR, WARNING, INFO }

data class ImportIssue(
    val code: ImportIssueCode,
    val severity: ImportIssueSeverity,
    val count: Int,
    val rowIndexes: List<Int> = emptyList(),
)

/** Aggregates parser/session counters into a bounded, local-only pre-commit report. */
object ImportIssueReport {
    fun build(
        totalRows: Int,
        invalidDates: Int,
        invalidAmounts: Int,
        skipped: Int,
        excludedRowIndexes: Set<Int> = emptySet(),
        ambiguousRowIndexes: Set<Int> = emptySet(),
        duplicateRowIndexes: Set<Int> = emptySet(),
    ): List<ImportIssue> {
        val issues = mutableListOf<ImportIssue>()
        if (invalidDates > 0) issues += ImportIssue(ImportIssueCode.INVALID_DATE, ImportIssueSeverity.ERROR, invalidDates)
        if (invalidAmounts > 0) issues += ImportIssue(ImportIssueCode.INVALID_AMOUNT, ImportIssueSeverity.ERROR, invalidAmounts)
        if (skipped > 0) issues += ImportIssue(ImportIssueCode.SKIPPED_ROW, ImportIssueSeverity.WARNING, skipped)
        if (excludedRowIndexes.isNotEmpty()) {
            issues += ImportIssue(
                ImportIssueCode.EXCLUDED_BY_USER,
                ImportIssueSeverity.INFO,
                excludedRowIndexes.size,
                excludedRowIndexes.sorted(),
            )
        }
        if (ambiguousRowIndexes.isNotEmpty()) {
            issues += ImportIssue(
                ImportIssueCode.AMBIGUOUS_TRANSFER,
                ImportIssueSeverity.WARNING,
                ambiguousRowIndexes.size,
                ambiguousRowIndexes.sorted(),
            )
        }
        if (duplicateRowIndexes.isNotEmpty()) {
            issues += ImportIssue(
                ImportIssueCode.DUPLICATE_CANDIDATE,
                ImportIssueSeverity.WARNING,
                duplicateRowIndexes.size,
                duplicateRowIndexes.filter { it in 0 until totalRows }.sorted(),
            )
        }
        return issues
    }

    fun validRowCount(totalRows: Int, excludedRowIndexes: Set<Int>): Int =
        (0 until totalRows).count { it !in excludedRowIndexes }
}
