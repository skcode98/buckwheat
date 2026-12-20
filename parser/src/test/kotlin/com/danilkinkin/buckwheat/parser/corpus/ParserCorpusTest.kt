package com.danilkinkin.buckwheat.parser.corpus

import com.danilkinkin.buckwheat.parser.MoneyNotificationParser
import com.danilkinkin.buckwheat.parser.ParsedStatementRow
import com.danilkinkin.buckwheat.parser.StatementParser
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal
import java.time.ZoneId

/**
 * Data-driven corpus harness. One failing fixture does not stop the rest: every mismatch
 * is collected and reported together, so a new bank template can be added as data only.
 */
class ParserCorpusTest {

    @Test
    fun notificationCorpus() {
        val failures = mutableListOf<String>()
        for (case in NotificationCorpus.all) {
            val parsed = MoneyNotificationParser.parse(
                packageName = case.pkg,
                title = case.title,
                text = case.text,
                detectedAtEpochMillis = case.at,
                knownSource = case.knownSource,
            )
            val expected = case.expected
            if (expected == null) {
                if (parsed != null) {
                    failures += "${case.name}: expected rejection, got $parsed"
                }
                continue
            }
            if (parsed == null) {
                failures += "${case.name}: expected a capture, got null"
                continue
            }
            expected.amount?.let {
                if (BigDecimal(it).compareTo(parsed.amount) != 0) {
                    failures += "${case.name}: amount expected $it, got ${parsed.amount}"
                }
            }
            expected.type?.let {
                if (it != parsed.type) failures += "${case.name}: type expected $it, got ${parsed.type}"
            }
            expected.merchant?.let {
                if (it != parsed.merchant) {
                    failures += "${case.name}: merchant expected $it, got ${parsed.merchant}"
                }
            }
            expected.currency?.let {
                if (it != parsed.currencyCode) {
                    failures += "${case.name}: currency expected $it, got ${parsed.currencyCode}"
                }
            }
            expected.accountHint?.let {
                if (it != parsed.accountHintDigits) {
                    failures += "${case.name}: account hint expected $it, got ${parsed.accountHintDigits}"
                }
            }
            expected.reference?.let {
                if (it != parsed.reference) {
                    failures += "${case.name}: reference expected $it, got ${parsed.reference}"
                }
            }
            if (expected.noReference && parsed.reference != null) {
                failures += "${case.name}: expected no reference, got ${parsed.reference}"
            }
            expected.confidence?.let {
                if (kotlin.math.abs(it - parsed.confidence) > 1e-9) {
                    failures += "${case.name}: confidence expected $it, got ${parsed.confidence}"
                }
            }
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    @Test
    fun statementCsvCorpus() {
        val failures = mutableListOf<String>()
        for (case in StatementCorpus.csvCases) {
            val result = StatementParser.parseCsv(case.csv)
            checkRows(case.name, case.expected, result.rows, failures)
            case.skipped?.let {
                if (it != result.skipped) {
                    failures += "${case.name}: skipped expected $it, got ${result.skipped}"
                }
            }
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    @Test
    fun statementPdfLineCorpus() {
        val failures = mutableListOf<String>()
        for (case in StatementCorpus.pdfLineCases) {
            val result = StatementParser.parseTextLines(case.lines)
            checkRows(case.name, case.expected, result.rows, failures)
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    private fun checkRows(
        name: String,
        expected: List<ExpectedRow>,
        actual: List<ParsedStatementRow>,
        failures: MutableList<String>,
    ) {
        if (expected.size != actual.size) {
            failures += "$name: expected ${expected.size} rows, got ${actual.size}"
            return
        }
        expected.zip(actual).forEachIndexed { index, (want, got) ->
            want.date?.let {
                val actual = got.date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate()
                if (it != actual) failures += "$name[$index]: date expected $it, got $actual"
            }
            want.commentContains?.let {
                if (!got.comment.contains(it)) {
                    failures += "$name[$index]: comment expected to contain '$it', got '${got.comment}'"
                }
            }
            want.type?.let {
                if (it != got.type) failures += "$name[$index]: type expected $it, got ${got.type}"
            }
            want.amount?.let {
                if (BigDecimal(it).compareTo(got.amount) != 0) {
                    failures += "$name[$index]: amount expected $it, got ${got.amount}"
                }
            }
        }
    }
}
