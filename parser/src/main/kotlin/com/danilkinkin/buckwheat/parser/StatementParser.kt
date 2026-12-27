package com.danilkinkin.buckwheat.parser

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
    val type: MoneyDirection,
    val amount: BigDecimal,
)

data class StatementParseResult(
    val rows: List<ParsedStatementRow>,
    val skipped: Int,
    // Last balance the statement reports (closing balance), when the source carries
    // one: a balance column's final value or an explicit "closing balance" line.
    // Null when the file has none. Optional so existing callers stay source-compatible.
    val closingBalance: BigDecimal? = null,
    val invalidDates: Int = 0,
    val invalidAmounts: Int = 0,
)

// Which source-table columns feed each app field. -1 = column not mapped. Detected
// automatically from the header row (detectColumns) but overridable by the user in the
// Advanced mapping UI when a bank's headers don't match expectations.
enum class StatementDateOrder { AUTO, DMY, MDY, YMD }

data class ColumnMapping(
    val headerRowIndex: Int = -1,
    val dateIndex: Int = -1,
    val descriptionIndex: Int = -1,
    val amountIndex: Int = -1,
    val debitIndex: Int = -1,
    val creditIndex: Int = -1,
    val typeIndex: Int = -1,
    // Running-balance column: only read for the closing balance, never for rows.
    val balanceIndex: Int = -1,
    val dateOrder: StatementDateOrder = StatementDateOrder.AUTO,
    val positiveIsExpense: Boolean = false,
) {
    val isUsable: Boolean
        get() {
            val fields = listOf(dateIndex, descriptionIndex, amountIndex, debitIndex, creditIndex,
                typeIndex, balanceIndex).filter { it >= 0 }
            return dateIndex >= 0 && (amountIndex >= 0 || debitIndex >= 0 || creditIndex >= 0) &&
                fields.size == fields.distinct().size
        }
}

// Pure, dependency-free bank statement parser. Handles the shapes real bank exports use:
// a header row naming date/description/debit/credit/amount columns, debit+credit column
// pairs, or one signed amount column (optionally with a Dr/Cr type column). Dates may be
// `dd/MM/yyyy`, `yyyy-MM-dd`, `dd MMM yyyy`, Excel serials (from XLSX numeric date cells),
// etc. Neither balance columns nor zero rows ever produce a transaction.
object StatementParser {

    // Substrings that mark a description/narration column in bank statement headers.
    private val DESCRIPTION_HEADER_WORDS = listOf(
        "description", "narration", "particulars", "details", "comment", "remark",
        "merchant", "payee", "purpose",
    )

    fun parseCsv(text: String): StatementParseResult = parseTable(splitCsv(text))

    // Sniff delimiter (comma/semicolon/tab/pipe) from first non-empty lines; falls back to comma.
    internal fun sniffDelimiter(text: String): Char {
        val candidates = charArrayOf(',', ';', '\t', '|')
        val lines = text.removePrefix("\uFEFF").lineSequence()
            .filter { it.isNotBlank() }
            .take(12)
            .toList()
        if (lines.isEmpty()) return ','
        var best = ','
        var bestScore = Int.MIN_VALUE
        // Count only delimiters outside quoted cells: a `;` file whose descriptions
        // quote commas (and decimal commas) must not be sniffed as comma-delimited.
        fun countOutsideQuotes(line: String, d: Char): Int {
            var inQuotes = false
            var count = 0
            var i = 0
            while (i < line.length) {
                val ch = line[i]
                if (ch == '"') {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                } else if (!inQuotes && ch == d) {
                    count++
                }
                i++
            }
            return count
        }

        for (d in candidates) {
            var score = 0
            var rowsWith = 0
            for (line in lines) {
                val c = countOutsideQuotes(line, d)
                if (c > 0) {
                    rowsWith++
                    score += c
                }
            }
            // prefer delimiter present on most lines, then higher total count; prefer comma on tie
            val adjusted = rowsWith * 100 + score
            if (adjusted > bestScore) {
                bestScore = adjusted
                best = d
            }
        }
        return best
    }

    // Best-effort statement extraction from OCR lines (PDF imports): one transaction per
    // line carrying a date and at least one amount. The first amount is the transaction
    // amount (later amounts are treated as the running balance typical of bank PDFs);
    // explicit signs and Dr/Cr markers decide direction, unsigned amounts default to
    // SPENT. Lines without a date are treated as headers/continuations and ignored;
    // balance-carried lines and date-without-amount lines count as skipped. The import
    // preview screen lets the user verify rows before anything is written.
    fun parseTextLines(
        lines: List<String>,
        order: StatementDateOrder = StatementDateOrder.AUTO,
    ): StatementParseResult {
        val dayFirst = detectSlashDateDayFirst(lines.asSequence()) ?: defaultSlashDateDayFirst()
        val rows = mutableListOf<ParsedStatementRow>()
        var skipped = 0
        var closingBalance: BigDecimal? = null
        val pairedHeader = Regex("""(?i)\b(withdrawals?|debit|debits)\b.*\b(deposits?|credit|credits)\b.*\bbalance\b""")
        val hasPair = lines.any { pairedHeader.containsMatchIn(it) }
        val spacedDate = Regex("""\b(\d{1,4})\s*([/.-])\s*(\d{1,2})\s*([/.-])\s*(\d{2,4})\b""")
        for (rawLine in lines) {
            val line = rawLine.trim().replace(spacedDate, "$1$2$3$4$5")
            if (line.isEmpty()) continue
            val lower = line.lowercase(Locale.ROOT)
            val dateMatch = DATE_TOKEN_REGEXES.firstNotNullOfOrNull { it.find(line) }
            if (dateMatch == null) {
                // Balance footers usually carry no date: read them before the date gate.
                if (CLOSING_BALANCE_MARKERS.any { it in lower }) {
                    AMOUNT_TOKEN_REGEX.findAll(line)
                        .mapNotNull { parseStatementAmount(it.value) }
                        .lastOrNull()
                        ?.let { closingBalance = it }
                }
                continue
            }
            val date = parseStatementDate(dateMatch.value, dayFirst = dayFirst, order = order)
            if (date == null) {
                skipped++
                continue
            }
            if (BALANCE_LINE_MARKERS.any { it in lower }) {
                if (CLOSING_BALANCE_MARKERS.any { it in lower }) {
                    AMOUNT_TOKEN_REGEX.findAll(line)
                        .mapNotNull { parseStatementAmount(it.value) }
                        .lastOrNull()
                        ?.let { closingBalance = it }
                }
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
            val (firstMatch, debit) = amounts.first()
            val pair = hasPair && amounts.size == 3
            val credit = if (pair) amounts[1].second else BigDecimal.ZERO
            val firstAmount = if (pair && debit.signum() == 0) credit else debit
            // Paired mode only when the line carries debit, credit and balance explicitly.
            // Two-amount lines (amount + balance, the common PDF shape) keep the classic
            // first-amount behaviour above, even under a Debit/Credit/Balance header.
            if (firstAmount.signum() == 0 || (pair && debit.signum() != 0 && credit.signum() != 0)) {
                skipped++
                continue
            }
            val type = when {
                pair -> if (credit.signum() != 0) MoneyDirection.INCOME else MoneyDirection.SPENT
                firstAmount.signum() < 0 -> MoneyDirection.SPENT
                firstMatch.value.trimStart().startsWith("+") -> MoneyDirection.INCOME
                DR_TOKEN_REGEX.containsMatchIn(line) -> MoneyDirection.SPENT
                CR_TOKEN_REGEX.containsMatchIn(line) -> MoneyDirection.INCOME
                INCOME_WORD_REGEX.containsMatchIn(line) -> MoneyDirection.INCOME
                else -> MoneyDirection.SPENT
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
        return StatementParseResult(rows, skipped, closingBalance)
    }

    fun parseTable(table: List<List<String>>): StatementParseResult =
        parseTable(table, detectColumns(table))

    fun parseTable(
        table: List<List<String>>,
        mapping: ColumnMapping,
        excel1904: Boolean = false,
    ): StatementParseResult {
        if (!mapping.isUsable || mapping.headerRowIndex !in -1 until table.size) {
            return StatementParseResult(emptyList(), table.size)
        }

        fun cell(row: List<String>, index: Int): String =
            if (index < 0 || index >= row.size) "" else row[index].trim()

        val headerRow = table.getOrNull(mapping.headerRowIndex).orEmpty()
        // Detect the slash-date order from the date column before parsing rows.
        val dayFirst = detectSlashDateDayFirst(
            table.asSequence()
                .drop(mapping.headerRowIndex + 1)
                .map { row -> row.getOrNull(mapping.dateIndex) ?: "" },
        ) ?: defaultSlashDateDayFirst()
        val rows = mutableListOf<ParsedStatementRow>()
        var skipped = 0
        var closingBalance: BigDecimal? = null
        var latest: Date? = null
        var explicitBalance: BigDecimal? = null
        var invalidDates = 0
        var invalidAmounts = 0
        for (row in table.subList(mapping.headerRowIndex + 1, table.size)) {
            if (row.all { it.isBlank() }) continue
            // Repeated header rows (multi-month concatenated exports) are not data rows.
            if (row.size == headerRow.size &&
                row.indices.all { normalizeHeader(row[it]) == normalizeHeader(headerRow[it]) }
            ) {
                continue
            }

            val balance = parseStatementAmount(cell(row, mapping.balanceIndex))
            val label = (cell(row, mapping.dateIndex) + " " + cell(row, mapping.descriptionIndex))
                .trim().lowercase(Locale.ROOT)
            if (CLOSING_BALANCE_MARKERS.any { label.startsWith(it) }) {
                explicitBalance = balance
                continue
            }
            if (BALANCE_LINE_MARKERS.any { label.startsWith(it) }) continue
            val date = parseStatementDate(cell(row, mapping.dateIndex), excel1904, dayFirst, mapping.dateOrder)
            if (date == null) {
                skipped++
                invalidDates++
                continue
            }
            val comment = cell(row, mapping.descriptionIndex)
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(MAX_COMMENT_LENGTH)

            val routed = routeAmount(
                debit = cell(row, mapping.debitIndex),
                credit = cell(row, mapping.creditIndex),
                amount = cell(row, mapping.amountIndex),
                typeCell = cell(row, mapping.typeIndex),
                hasDebitCreditColumns = mapping.debitIndex >= 0 || mapping.creditIndex >= 0,
                positiveIsExpense = mapping.positiveIsExpense,
            )
            val magnitude = routed?.second?.setScale(2, RoundingMode.HALF_EVEN)
            if (routed == null || magnitude == null || magnitude.signum() <= 0) {
                skipped++
                invalidAmounts++
                continue
            }
            // Bank exports can be newest first. Never carry an older balance onto
            // a newer purchase whose balance is missing.
            if (latest == null || date >= latest) {
                latest = date
                closingBalance = balance
            }
            rows += ParsedStatementRow(date, comment, routed.first, magnitude)
        }
        return StatementParseResult(rows, skipped, explicitBalance ?: closingBalance, invalidDates, invalidAmounts)
    }

    // Auto-detect the column layout from the most header-like row in the first rows of
    // the table (bank statements often carry preamble lines before the real header).
    // Matching is contains-based on normalized headers, so variants like
    // "Debit Amount (INR)" or "Txn Amount" still map; debit/credit win over the
    // generic amount match, and a transaction-date column wins over value date.
    fun detectColumns(table: List<List<String>>): ColumnMapping {
        var best: ColumnMapping? = null
        var bestScore = -1
        val scanLimit = minOf(table.size, MAX_HEADER_SCAN_ROWS)
        for (rowIndex in 0 until scanLimit) {
            val candidate = mapHeaderRow(table[rowIndex], rowIndex)
            val score = headerScore(candidate)
            if (score > bestScore) {
                bestScore = score
                best = candidate
            }
        }
        return best ?: ColumnMapping()
    }

    // Candidate header rows for manual picker (includes rows with any header signal).
    fun headerRowCandidates(table: List<List<String>>): List<Int> {
        val scanLimit = minOf(table.size, MAX_HEADER_SCAN_ROWS)
        return (0 until scanLimit).filter { rowIndex ->
            val row = table[rowIndex]
            row.any { it.isNotBlank() } && headerScore(mapHeaderRow(row, rowIndex)) > 0
        }
    }

    fun mappingForHeaderRow(table: List<List<String>>, headerRowIndex: Int): ColumnMapping {
        if (headerRowIndex !in table.indices) return ColumnMapping()
        return mapHeaderRow(table[headerRowIndex], headerRowIndex)
    }

    private fun headerScore(mapping: ColumnMapping): Int {
        var score = 0
        if (mapping.dateIndex >= 0) score += 3
        if (mapping.amountIndex >= 0 || mapping.debitIndex >= 0 || mapping.creditIndex >= 0) score += 3
        if (mapping.descriptionIndex >= 0) score += 1
        if (mapping.debitIndex >= 0 && mapping.creditIndex >= 0) score += 1
        if (mapping.typeIndex >= 0) score += 1
        return score
    }

    private fun mapHeaderRow(header: List<String>, rowIndex: Int): ColumnMapping {
        val normalized = header.map { normalizeHeader(it) }
        var dateIndex = -1
        var datePreference = Int.MAX_VALUE
        var descriptionIndex = -1
        var amountIndex = -1
        var debitIndex = -1
        var creditIndex = -1
        var typeIndex = -1
        var balanceIndex = -1

        normalized.forEachIndexed { index, name ->
            if (name.isEmpty()) return@forEachIndexed
            when {
                debitIndex < 0 && (name.contains("debit") || name.contains("withdraw")) -> debitIndex = index
                creditIndex < 0 && (name.contains("credit") || name.contains("deposit")) -> creditIndex = index
                name == "dr" || name == "dramount" -> if (debitIndex < 0) debitIndex = index
                name == "cr" || name == "cramount" -> if (creditIndex < 0) creditIndex = index
                // Before the amount branch: "Balance Amount" is a balance, not a row amount.
                balanceIndex < 0 && name.contains("balance") -> balanceIndex = index
                name.contains("date") -> {
                    // Prefer a transaction/posting date over value date (ICICI has both).
                    val preference = when {
                        name.contains("transaction") || name.contains("txn") -> 0
                        name.contains("posting") || name.contains("post") -> 1
                        name.contains("value") -> 3
                        else -> 2
                    }
                    if (preference < datePreference) {
                        datePreference = preference
                        dateIndex = index
                    }
                }
                amountIndex < 0 && (name.contains("amount") || name == "value" || name == "sum") -> amountIndex = index
                descriptionIndex < 0 && DESCRIPTION_HEADER_WORDS.any { name.contains(it) } -> descriptionIndex = index
                typeIndex < 0 && (name == "type" || name == "drcr" || name == "direction" ||
                    name == "txntype" || name == "transactiontype") -> typeIndex = index
            }
        }

        return ColumnMapping(
            headerRowIndex = rowIndex,
            dateIndex = dateIndex,
            descriptionIndex = descriptionIndex,
            amountIndex = amountIndex,
            debitIndex = debitIndex,
            creditIndex = creditIndex,
            typeIndex = typeIndex,
            balanceIndex = balanceIndex,
        )
    }

    private const val MAX_HEADER_SCAN_ROWS = 50

    private const val MAX_COMMENT_LENGTH = 120

    private val DATE_TOKEN_REGEXES = listOf(
        Regex("""\d{4}-\d{2}-\d{2}"""),
        Regex("""\d{1,2}[/-]\d{1,2}[/-]\d{2,4}"""),
        Regex("""\d{1,2}\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\s+\d{4}""", RegexOption.IGNORE_CASE),
        Regex("""\d{1,2}-(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*-\d{2,4}""", RegexOption.IGNORE_CASE),
        Regex("""(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\s+\d{1,2},?\s+\d{4}""", RegexOption.IGNORE_CASE),
    )
    private val AMOUNT_TOKEN_REGEX = Regex("""\(?-?\+?[\d][\d,]*(?:\.\d{2})\)?""")
    private val DR_TOKEN_REGEX = Regex("""(?i)\bdr\.?\b""")
    private val CR_TOKEN_REGEX = Regex("""(?i)\bcr\.?\b""")
    private val INCOME_WORD_REGEX = Regex("""(?i)\b(credited|received|deposited|refund)\b""")
    private val BALANCE_LINE_MARKERS = listOf(
        "opening balance", "closing balance", "balance b/f", "brought forward", "carried forward",
    )
    // Of those, only the ones that report the balance at the END of the statement.
    private val CLOSING_BALANCE_MARKERS = listOf(
        "closing balance", "closing bal", "balance c/f", "carried forward",
    )

    // Returns (direction, positive amount) or null for zero/unparseable rows.
    private fun routeAmount(
        debit: String,
        credit: String,
        amount: String,
        typeCell: String,
        hasDebitCreditColumns: Boolean,
        positiveIsExpense: Boolean = false,
    ): Pair<MoneyDirection, BigDecimal>? {
        val marker = typeCell.lowercase().trim().trimEnd('.')
        val direction = when {
            marker.isEmpty() -> null
            "credit" in marker || "deposit" in marker || marker in setOf("cr", "in", "income") ->
                MoneyDirection.INCOME
            "debit" in marker || "withdraw" in marker || marker in setOf("dr", "out", "spent", "expense") ->
                MoneyDirection.SPENT
            else -> return null
        }
        if (hasDebitCreditColumns) {
            val spent = parseStatementAmount(debit)?.abs()?.takeIf { it.signum() > 0 }
            val received = parseStatementAmount(credit)?.abs()?.takeIf { it.signum() > 0 }
            if ((spent == null) == (received == null)) return null
            val side = if (spent != null) MoneyDirection.SPENT else MoneyDirection.INCOME
            if (direction != null && direction != side) return null
            return side to (spent ?: received ?: return null)
        }

        val signed = parseStatementAmount(amount) ?: return null
        if (direction != null) {
            if (directionSuffix(amount)?.let { it != direction } == true) return null
            return direction to signed.abs()
        }
        // An explicit trailing Dr/Cr (or trailing minus) in the amount cell outranks the
        // sign convention: parseStatementAmount strips those markers, and losing them
        // turned every unsigned debit into INCOME.
        directionSuffix(amount)?.let { direction ->
            val magnitude = signed.abs()
            if (magnitude.signum() == 0) return null
            return direction to magnitude
        }
        return when {
            signed.signum() == 0 -> null
            (signed.signum() > 0) == positiveIsExpense -> MoneyDirection.SPENT to signed.abs()
            else -> MoneyDirection.INCOME to signed.abs()
        }
    }

    // Direction written inside the amount cell itself: "1,250.00 Dr", "500.00 CR",
    // "250.00-" (trailing-minus accounting). Null when the cell carries no marker.
    private fun directionSuffix(raw: String): MoneyDirection? {
        val upper = raw.trim().uppercase(Locale.ROOT).trimEnd('.')
        return when {
            upper.endsWith(" DR") || upper.endsWith("DR") && upper.length > 2 -> MoneyDirection.SPENT
            upper.endsWith(" CR") || upper.endsWith("CR") && upper.length > 2 -> MoneyDirection.INCOME
            upper.endsWith("-") -> MoneyDirection.SPENT
            else -> null
        }
    }

    private fun normalizeHeader(raw: String): String =
        raw.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    // Minimal RFC-4180-ish splitter: quoted cells, doubled quotes, CRLF, embedded newlines.
    fun splitCsv(text: String): List<List<String>> =
        splitDelimited(text.removePrefix("\uFEFF"), sniffDelimiter(text))

    internal fun splitDelimited(text: String, delimiter: Char): List<List<String>> {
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
                    delimiter -> {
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
    // Public: :app reuses this for balance/transfer/search amount fields.
    private val directionEnd = Regex("""(?i)(?:dr|cr)\.?$""")
    private val currencyEdge = Regex("""(?i)^(?:rs\.?|USD|EUR|GBP|INR|CHF|JPY|AUD|CAD|AED|\p{Sc})|(?:USD|EUR|GBP|INR|CHF|JPY|AUD|CAD|AED|\p{Sc})$""")
    private val groupSpace = Regex("""[\s\u00a0\u202f]""")
    private val numericCell = Regex(
        """(?:\d+|[.,]\d+|\d{1,3}(?:[\s\u00a0\u202f]\d{3})+|\d{1,3}(?:,\d{2})*,\d{3}|\d{1,3}(?:,\d{3})+|\d{1,3}(?:\.\d{3})+)(?:[.,]\d+)?""",
    )

    fun parseStatementAmount(raw: String): BigDecimal? {
        var text = raw.trim()
        if (text.isEmpty()) return null

        var negative = false
        if (text.startsWith("(") && text.endsWith(")")) {
            negative = true
            text = text.drop(1).dropLast(1).trim()
        }
        text = text.replace(directionEnd, "").trim()
        if (text.startsWith("-")) negative = true
        text = text.removePrefix("+").removePrefix("-").trim()
            .replace(currencyEdge, "").trim()
        if (text.startsWith("-")) negative = true
        text = text.removePrefix("-").removeSuffix("-").trim()
        if (!numericCell.matches(text)) return null
        val cleaned = text.replace(groupSpace, "")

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

    internal fun parseStatementDate(
        raw: String,
        excel1904: Boolean = false,
        dayFirst: Boolean = defaultSlashDateDayFirst(),
        order: StatementDateOrder = StatementDateOrder.AUTO,
    ): Date? {
        val text = normalizeMonthCase(raw.trim())
        if (text.isEmpty()) return null

        // Excel serial day (numeric date cells from XLSX). 1900 system uses the
        // 1899-12-30 epoch (compensates the classic leap-year bug); the 1904
        // system (workbookPr date1904) counts plain days from 1904-01-01.
        if (text.matches(Regex("\\d+(\\.\\d+)?"))) {
            val serial = text.toDoubleOrNull()
            if (serial != null && serial in 20000.0..90000.0) {
                val epoch = if (excel1904) LocalDate.of(1904, 1, 1) else LocalDate.of(1899, 12, 30)
                val seconds = kotlin.math.round((serial - serial.toLong()) * 86400).toLong()
                return Date.from(epoch.plusDays(serial.toLong()).atStartOfDay().plusSeconds(seconds)
                    .atZone(ZoneId.systemDefault()).toInstant())
            }
        }

        if (order != StatementDateOrder.AUTO) {
            val parts = numericDate.matchEntire(text)
            if (parts != null) {
                val (a, b, c, time) = parts.destructured
                val (year, month, day) = when (order) {
                    StatementDateOrder.DMY -> Triple(c, b, a)
                    StatementDateOrder.MDY -> Triple(c, a, b)
                    else -> Triple(a, b, c)
                }
                if (year.length !in listOf(2, 4)) return null
                return try {
                    val date = LocalDate.of(year.toInt() + if (year.length == 2) 2000 else 0, month.toInt(), day.toInt())
                    val clock = if (time.isEmpty()) java.time.LocalTime.MIDNIGHT
                        else java.time.LocalTime.parse(time, formatter("H:mm[:ss][.SSS]"))
                    Date.from(date.atTime(clock).atZone(ZoneId.systemDefault()).toInstant())
                } catch (_: java.time.DateTimeException) { null }
            }
        }
        if ('T' in text) {
            try {
                return Date.from(LocalDateTime.parse(text).atZone(ZoneId.systemDefault()).toInstant())
            } catch (_: DateTimeParseException) {}
        }
        for (pattern in dateTimePatterns(dayFirst)) {
            try {
                val parsed = LocalDateTime.parse(text, formatter(pattern))
                return Date.from(parsed.atZone(ZoneId.systemDefault()).toInstant())
            } catch (_: DateTimeParseException) {
            }
        }
        for (pattern in datePatterns(dayFirst)) {
            try {
                val parsed = LocalDate.parse(text, formatter(pattern))
                return dateToDate(parsed)
            } catch (_: DateTimeParseException) {
            }
        }
        return null
    }

    // DateTimeFormatter month parsing is case-sensitive ("DEC" fails, "Dec" works) and
    // bank exports shout months in uppercase — fold any month token to Titlecase first.
    private val monthTokenRegex = Regex(
        """(?i)\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*""",
    )

    private fun normalizeMonthCase(text: String): String =
        monthTokenRegex.replace(text) { match ->
            match.value.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
        }

    private fun dateToDate(date: LocalDate): Date =
        Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant())

    private val numericDate = Regex("""(\d{1,4})[./-](\d{1,2})[./-](\d{1,4})(?:[ T](\d{1,2}:\d{2}(?::\d{2}(?:\.\d{3})?)?))?""")

    private fun formatter(pattern: String): DateTimeFormatter =
        DateTimeFormatter.ofPattern(pattern.replace("y", "u"), Locale.ENGLISH)
            .withResolverStyle(java.time.format.ResolverStyle.STRICT)

    // Ambiguous slash dates (dd/MM vs MM/dd): the order is decided per file by
    // detectSlashDateDayFirst, falling back to the device locale. The pairs are
    // tried first because both members match the same strings.
    private fun dateTimePatterns(dayFirst: Boolean): List<String> {
        val slash = if (dayFirst) {
            DAY_FIRST_DATE_TIME_PATTERNS + MONTH_FIRST_DATE_TIME_PATTERNS
        } else {
            MONTH_FIRST_DATE_TIME_PATTERNS + DAY_FIRST_DATE_TIME_PATTERNS
        }
        return slash + DATE_TIME_PATTERNS
    }

    private fun datePatterns(dayFirst: Boolean): List<String> {
        val slash = if (dayFirst) {
            DAY_FIRST_DATE_PATTERNS + MONTH_FIRST_DATE_PATTERNS
        } else {
            MONTH_FIRST_DATE_PATTERNS + DAY_FIRST_DATE_PATTERNS
        }
        return slash + DATE_PATTERNS
    }

    private val DAY_FIRST_DATE_TIME_PATTERNS = listOf(
        "dd/MM/yyyy HH:mm:ss",
        "dd/MM/yyyy HH:mm",
        "dd/MM/yy HH:mm",
        "dd/MM/yy, h:mm a",
    )

    private val MONTH_FIRST_DATE_TIME_PATTERNS = listOf(
        "MM/dd/yyyy HH:mm:ss",
        "MM/dd/yyyy HH:mm",
        "MM/dd/yy HH:mm",
        "MM/dd/yy, h:mm a",
    )

    private val DATE_TIME_PATTERNS = listOf(
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
        "yyyy-MM-dd'T'HH:mm:ss",
        "dd-MM-yyyy HH:mm:ss",
        "dd-MM-yyyy HH:mm",
        "dd MMM yyyy HH:mm",
    )

    private val DAY_FIRST_DATE_PATTERNS = listOf(
        "dd/MM/yyyy",
        "dd/MM/yy",
    )

    private val MONTH_FIRST_DATE_PATTERNS = listOf(
        "MM/dd/yyyy",
        "MM/dd/yy",
    )

    private val DATE_PATTERNS = listOf(
        "dd-MM-yyyy",
        "yyyy-MM-dd",
        "yyyy/MM/dd",
        "dd.MM.yyyy",
        "dd MMM yyyy",
        "dd MMMM yyyy",
        "dd-MMM-yyyy",
        "dd-MMM-yy",
        "MMM dd, yyyy",
        "MMMM dd, yyyy",
    )
}

/**
 * Decide the slash-date order for a statement from its own cells: any token with a
 * first component > 12 proves day-first, any with a second component > 12 proves
 * month-first. Returns null when the samples are all ambiguous.
 */
fun detectSlashDateDayFirst(samples: Sequence<String>): Boolean? {
    for (sample in samples) {
        for (match in SLASH_DATE_TOKEN_REGEX.findAll(sample)) {
            val first = match.groupValues[1].toIntOrNull() ?: continue
            val second = match.groupValues[2].toIntOrNull() ?: continue
            if (first > 12 && second <= 12) return true
            if (second > 12 && first <= 12) return false
        }
    }
    return null
}

/** Fallback when a file gives no decisive date: the device locale's convention. */
fun defaultSlashDateDayFirst(): Boolean =
    Locale.getDefault().country !in MONTH_FIRST_COUNTRIES

private val SLASH_DATE_TOKEN_REGEX = Regex("""(\d{1,2})/(\d{1,2})/(\d{2,4})""")

// Countries that write months before days.
private val MONTH_FIRST_COUNTRIES = setOf(
    "US", "PH", "MY", "BO", "SV", "HN", "NI", "PA", "EC", "PR", "GT",
)
