package com.danilkinkin.buckwheat.parser.corpus

import com.danilkinkin.buckwheat.parser.MoneyDirection
import java.time.LocalDate

/** One expected statement row; null fields are not checked. */
data class ExpectedRow(
    val date: LocalDate? = null,
    val commentContains: String? = null,
    val type: MoneyDirection? = null,
    val amount: String? = null,
)

data class CsvCase(
    val name: String,
    val csv: String,
    val expected: List<ExpectedRow>,
    val skipped: Int? = null,
)

data class PdfLineCase(
    val name: String,
    val lines: List<String>,
    val expected: List<ExpectedRow>,
)
