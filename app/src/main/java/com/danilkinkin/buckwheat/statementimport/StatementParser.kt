package com.danilkinkin.buckwheat.statementimport

import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Date
import java.util.Locale

// One bank-statement row mapped onto a Buckwheat transaction: amount is always positive,
// direction lives in [type] (mirroring how Transaction rows are stored).
data class ParsedStatementRow(
    val date: Date,
    val comment: String,
    val type: TransactionType,
    val amount: BigDecimal,
)

data class StatementParseResult(
    val rows: List<ParsedStatementRow>,
    val skipped: Int,
)

// Pure, dependency-free bank statement parser. Handles the shapes real bank exports use:
// a header row naming date/description/debit/credit/amount columns, debit+credit column
// pairs, or one signed amount column (optionally with a Dr/Cr type column). Dates may be
// `dd/MM/yyyy`, `yyyy-MM-dd`, `dd MMM yyyy`, Excel serials (from XLSX numeric date cells),
// etc. Neither balance columns nor zero rows ever produce a transaction.
object StatementParser {

    private val dateColumnNames = setOf(
        "date", "valuedate", "txnDate".lowercase(), "transactiondate", "postingdate", "postdate",
    )
    private val descriptionColumnNames = setOf(
        "description", "narration", "particulars", "details", "comment", "comments",
        "remark", "remarks", "transactiondetails", "merchant", "payee", "purpose",
    )
    private val debitColumnNames = setOf(
        "debit", "debitamount", "withdrawal", "withdrawals", "dr", "debits", "out",
    )
    private val creditColumnNames = setOf(
        "credit", "creditamount", "deposit", "deposits", "cr", "credits", "in",
    )
    private val amountColumnNames = setOf(
        "amount", "txnamount", "transactionamount", "value", "sum",
    )
    private val typeColumnNames = setOf(
        "type", "txntype", "transactiontype", "drcr", "direction",
    )
    private val allHeaderNames = dateColumnNames + descriptionColumnNames + debitColumnNames +
        creditColumnNames + amountColumnNames + typeColumnNames +
        setOf("balance", "runningbalance", "availablebalance", "currency")

    fun parseCsv(text: String): StatementParseResult = parseTable(splitCsv(text))

    // Best-effort statement extraction from OCR lines (PDF imports): one transaction per
    // line carrying a date and at least one amount. The first amount is the transaction
    // amount (later amounts are treated as the running balance typical of bank PDFs);
    // explicit signs and Dr/Cr markers decide direction, unsigned amounts default to
    // SPENT. Lines without a date are treated as headers/continuations and ignored;
    // balance-carried lines and date-without-amount lines count as skipped. The import
    // preview screen lets the user verify rows before anything is written.
    fun parseTextLines(lines: List<String>): StatementParseResult {
        val rows = mutableListOf<ParsedStatementRow>()
        var skipped = 0
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val lower = line.lowercase(Locale.ROOT)
            val dateMatch = DATE_TOKEN_REGEXES.firstNotNullOfOrNull { it.find(line) }
            if (dateMatch == null) continue
            val date = parseStatementDate(dateMatch.value)
            if (date == null) {
                skipped++
                continue
            }
            if (BALANCE_LINE_MARKERS.any { it in lower }) {
                skipped++
                continue
            }
            val amounts = AMOUNT_TOKEN_REGEX.findAll(line)
                .filter { it.range.first > dateMatch.range.last }
                .mapNotNull { match ->
                    parseStatementAmount(match.value)?.let { match to it }
                }
                .toList()
            if (amounts.isEmpty()) {
                skipped++
                continue
            }
            val (firstMatch, firstAmount) = amounts.first()
            if (firstAmount.signum() == 0) {
                skipped++
                continue
            }
            val type = when {
                firstAmount.signum() < 0 -> TransactionType.SPENT
                firstMatch.value.trimStart().startsWith("+") -> TransactionType.INCOME
                DR_TOKEN_REGEX.containsMatchIn(line) -> TransactionType.SPENT
                CR_TOKEN_REGEX.containsMatchIn(line) -> TransactionType.INCOME
                INCOME_WORD_REGEX.containsMatchIn(line) -> TransactionType.INCOME
                else -> TransactionType.SPENT
            }
            var description = line.substring(dateMatch.range.last + 1, firstMatch.range.first)
            for (regex in DATE_TOKEN_REGEXES) {
                description = regex.replaceFirst(description, " ")
            }
            description = description
                .trim(' ', '|', '-', '–', '—', ':', ',', ';')
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(MAX_COMMENT_LENGTH)
            rows += ParsedStatementRow(
                date = date,
                comment = description,
                type = type,
                amount = firstAmount.abs().setScale(2, RoundingMode.HALF_EVEN),
            )
        }
        return StatementParseResult(rows, skipped)
    }

    fun parseTable(table: List<List<String>>): StatementParseResult {
        val headerIndex = table.indexOfFirst { row ->
            row.any { normalizeHeader(it) in allHeaderNames }
        }
        if (headerIndex < 0) return StatementParseResult(emptyList(), table.size)

        fun columnIndex(names: Set<String>): Int? {
            val header = table[headerIndex]
            return header.indexOfFirst { normalizeHeader(it) in names }.takeIf { it >= 0 }
        }

        val dateIndex = columnIndex(dateColumnNames)
            ?: return StatementParseResult(emptyList(), table.size)
        val descriptionIndex = columnIndex(descriptionColumnNames)
        val debitIndex = columnIndex(debitColumnNames)
        val creditIndex = columnIndex(creditColumnNames)
        val amountIndex = columnIndex(amountColumnNames)
        val typeIndex = columnIndex(typeColumnNames)
        if (amountIndex == null && debitIndex == null && creditIndex == null) {
            return StatementParseResult(emptyList(), table.size)
        }

        fun cell(row: List<String>, index: Int?): String =
            if (index == null || index < 0 || index >= row.size) "" else row[index].trim()

        val rows = mutableListOf<ParsedStatementRow>()
        var skipped = 0
        for (row in table.subList(headerIndex + 1, table.size)) {
            if (row.all { it.isBlank() }) continue

            val date = parseStatementDate(cell(row, dateIndex))
            if (date == null) {
                skipped++
                continue
            }
            val comment = cell(row, descriptionIndex)
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(MAX_COMMENT_LENGTH)

            val routed = routeAmount(
                debit = cell(row, debitIndex),
                credit = cell(row, creditIndex),
                amount = cell(row, amountIndex),
                typeCell = cell(row, typeIndex),
                hasDebitCreditColumns = debitIndex != null || creditIndex != null,
            )
            if (routed == null) {
                skipped++
                continue
            }

            rows += ParsedStatementRow(
                date = date,
                comment = comment,
                type = routed.first,
                amount = routed.second.setScale(2, RoundingMode.HALF_EVEN),
            )
        }
        return StatementParseResult(rows, skipped)
    }

    private const val MAX_COMMENT_LENGTH = 120

    private val DATE_TOKEN_REGEXES = listOf(
        Regex("""\d{4}-\d{2}-\d{2}"""),
        Regex("""\d{1,2}[/-]\d{1,2}[/-]\d{2,4}"""),
        Regex("""\d{1,2}\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\s+\d{4}""", RegexOption.IGNORE_CASE),
        Regex("""(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\s+\d{1,2},?\s+\d{4}""", RegexOption.IGNORE_CASE),
    )
    private val AMOUNT_TOKEN_REGEX = Regex("""\(?-?\+?[\d][\d,]*(?:\.\d{2})\)?""")
    private val DR_TOKEN_REGEX = Regex("""(?i)\bdr\.?\b""")
    private val CR_TOKEN_REGEX = Regex("""(?i)\bcr\.?\b""")
    private val INCOME_WORD_REGEX = Regex("""(?i)\b(credited|received|deposited|refund)\b""")
    private val BALANCE_LINE_MARKERS = listOf(
        "opening balance", "closing balance", "balance b/f", "brought forward", "carried forward",
    )

    // Returns (direction, positive amount) or null for zero/unparseable rows.
    private fun routeAmount(
        debit: String,
        credit: String,
        amount: String,
        typeCell: String,
        hasDebitCreditColumns: Boolean,
    ): Pair<TransactionType, BigDecimal>? {
        if (typeCell.isNotBlank()) {
            val raw = amount.ifBlank { debit.ifBlank { credit } }
            val value = parseStatementAmount(raw)?.abs() ?: return null
            if (value.signum() == 0) return null
            val marker = typeCell.lowercase()
            return when {
                "credit" in marker || "deposit" in marker ||
                    marker == "cr" || marker == "in" -> TransactionType.INCOME to value

                "debit" in marker || "withdraw" in marker ||
                    marker == "dr" || marker == "out" -> TransactionType.SPENT to value

                else -> null
            }
        }

        if (hasDebitCreditColumns) {
            val debitValue = parseStatementAmount(debit)?.abs()?.takeIf { it.signum() > 0 }
            if (debitValue != null) return TransactionType.SPENT to debitValue
            val creditValue = parseStatementAmount(credit)?.abs()?.takeIf { it.signum() > 0 }
            return creditValue?.let { TransactionType.INCOME to it }
        }

        val signed = parseStatementAmount(amount) ?: return null
        return when {
            signed.signum() > 0 -> TransactionType.INCOME to signed
            signed.signum() < 0 -> TransactionType.SPENT to signed.abs()
            else -> null
        }
    }

    private fun normalizeHeader(raw: String): String =
        raw.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    // Minimal RFC-4180-ish splitter: quoted cells, doubled quotes, CRLF, embedded newlines.
    internal fun splitCsv(text: String): List<List<String>> {
        val body = text.removePrefix("\uFEFF")
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < body.length && body[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    cell.append(c)
                }
            } else {
                when (c) {
                    '"' -> if (cell.isEmpty()) inQuotes = true else cell.append(c)
                    ',' -> {
                        row += cell.toString()
                        cell.clear()
                    }

                    '\r' -> Unit
                    '\n' -> {
                        row += cell.toString()
                        cell.clear()
                        rows += row
                        row = mutableListOf()
                    }

                    else -> cell.append(c)
                }
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row += cell.toString()
            rows += row
        }
        return rows
    }

    // Signed amount: "(1,234.00)" accounting negatives, leading minus, trailing Dr/Cr,
    // currency codes/symbols, and comma-as-thousands or decimal comma all tolerated.
    internal fun parseStatementAmount(raw: String): BigDecimal? {
        var text = raw.trim()
        if (text.isEmpty()) return null

        var negative = false
        if (text.startsWith("(") && text.endsWith(")")) {
            negative = true
            text = text.drop(1).dropLast(1).trim()
        }
        val upper = text.uppercase(Locale.ROOT)
        if (upper.endsWith(" DR")) {
            text = text.dropLast(3).trim()
        } else if (upper.endsWith(" CR")) {
            text = text.dropLast(3).trim()
        }
        text = text.replace(Regex("(?i)rs\\.?"), "")
        text = text.replace(
            Regex("(?i)\\b(USD|EUR|GBP|INR|CHF|JPY|AUD|CAD|AED)\\b"),
            "",
        )
        if (text.trimStart().startsWith("-")) negative = true
        var cleaned = text.filter { it.isDigit() || it == '.' || it == ',' }
        // A currency remnant like the dot in "Rs." can leave a stray leading dot
        // (".2500.00"); drop it when a real decimal point follows.
        while (cleaned.startsWith(".") && cleaned.indexOf('.', 1) >= 0) {
            cleaned = cleaned.drop(1)
        }
        if (cleaned.isEmpty() || cleaned == ".") return null

        val normalized = when {
            cleaned.contains('.') && cleaned.contains(',') -> {
                if (cleaned.lastIndexOf(',') > cleaned.lastIndexOf('.')) {
                    cleaned.replace(".", "").replace(',', '.')
                } else {
                    cleaned.replace(",", "")
                }
            }

            cleaned.contains(',') -> {
                val parts = cleaned.split(',')
                if (parts.size == 2 && parts[1].length in 1..2) {
                    cleaned.replace(',', '.')
                } else {
                    cleaned.replace(",", "")
                }
            }

            else -> cleaned
        }

        val value = normalized.toBigDecimalOrNull() ?: return null
        return if (negative) -value else value
    }

    internal fun parseStatementDate(raw: String): Date? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        // Excel serial day (numeric date cells from XLSX), 1900 system (with the classic
        // leap-year bug compensated by the 1899-12-30 epoch).
        if (text.matches(Regex("\\d+(\\.\\d+)?"))) {
            val serial = text.toDoubleOrNull()
            if (serial != null && serial in 20000.0..90000.0) {
                val date = LocalDate.of(1899, 12, 30).plusDays(serial.toLong())
                return dateToDate(date)
            }
        }

        for (pattern in DATE_TIME_PATTERNS) {
            try {
                val parsed = LocalDateTime.parse(text, formatter(pattern))
                return Date.from(parsed.atZone(ZoneId.systemDefault()).toInstant())
            } catch (_: DateTimeParseException) {
            }
        }
        for (pattern in DATE_PATTERNS) {
            try {
                val parsed = LocalDate.parse(text, formatter(pattern))
                return dateToDate(parsed)
            } catch (_: DateTimeParseException) {
            }
        }
        return null
    }

    private fun dateToDate(date: LocalDate): Date =
        Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant())

    private fun formatter(pattern: String): DateTimeFormatter =
        DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH)

    private val DATE_TIME_PATTERNS = listOf(
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
        "yyyy-MM-dd'T'HH:mm:ss",
        "dd/MM/yyyy HH:mm:ss",
        "dd/MM/yyyy HH:mm",
        "dd-MM-yyyy HH:mm:ss",
        "dd-MM-yyyy HH:mm",
        "MM/dd/yyyy HH:mm",
        "dd MMM yyyy HH:mm",
        "dd/MM/yy HH:mm",
        "dd/MM/yy, h:mm a",
        "MM/dd/yy, h:mm a",
    )

    private val DATE_PATTERNS = listOf(
        "dd/MM/yyyy",
        "dd-MM-yyyy",
        "yyyy-MM-dd",
        "yyyy/MM/dd",
        "dd.MM.yyyy",
        "dd MMM yyyy",
        "dd MMMM yyyy",
        "MMM dd, yyyy",
        "MMMM dd, yyyy",
        "dd/MM/yy",
        "MM/dd/yyyy",
    )
}
