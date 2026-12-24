package com.danilkinkin.buckwheat.parser.corpus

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
