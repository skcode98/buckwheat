package com.danilkinkin.buckwheat.parser.corpus

import com.danilkinkin.buckwheat.parser.MoneyDirection
import java.time.LocalDate

/** Masked statement fixtures: fake amounts/descriptions, public merchant names only. */
object StatementCorpus {
    val csvCases: List<CsvCase> = listOf(
        CsvCase(
            name = "comma csv with debit and credit columns",
            csv = """
                Date,Description,Debit,Credit
                01/12/2026,Groceries,250.00,
                02/12/2026,Salary,,50000.00
            """.trimIndent(),
            expected = listOf(
                ExpectedRow(
                    date = LocalDate.of(2026, 12, 1), commentContains = "Groceries",
                    type = MoneyDirection.SPENT, amount = "250.00",
                ),
                ExpectedRow(
                    date = LocalDate.of(2026, 12, 2), commentContains = "Salary",
                    type = MoneyDirection.INCOME, amount = "50000.00",
                ),
            ),
        ),
        CsvCase(
            name = "semicolon csv with decimal comma",
            csv = """
                Date;Description;Amount
                01/12/2026;Shop;-1.234,56
            """.trimIndent(),
            expected = listOf(
                ExpectedRow(
                    date = LocalDate.of(2026, 12, 1), commentContains = "Shop",
                    type = MoneyDirection.SPENT, amount = "1234.56",
                ),
            ),
        ),
        CsvCase(
            name = "tab csv with iso date and signed amount",
            csv = "Date\tNarration\tAmount\n2026-12-01\tRent\t-1000.00",
            expected = listOf(
                ExpectedRow(
                    date = LocalDate.of(2026, 12, 1), commentContains = "Rent",
                    type = MoneyDirection.SPENT, amount = "1000.00",
                ),
            ),
        ),
        CsvCase(
            name = "pipe csv with dr cr type column",
            csv = "Date|Description|Amount|Type\n01/12/2026|Refund|500|Cr",
            expected = listOf(
                ExpectedRow(
                    date = LocalDate.of(2026, 12, 1), commentContains = "Refund",
                    type = MoneyDirection.INCOME, amount = "500.00",
                ),
            ),
        ),
        CsvCase(
            name = "header without usable amount column skips all rows",
            csv = "Date,Description\n01/12/2026,Groceries",
            expected = emptyList(),
            // Current parseTable counts the unusable header row as skipped too.
            skipped = 2,
        ),
    )

    val pdfLineCases: List<PdfLineCase> = listOf(
        PdfLineCase(
            name = "pdf line unsigned amount defaults to spent",
            lines = listOf("01/12/2026 UPI/PAYTM/123456 Groceries Mart 1,500.00 9,000.00"),
            expected = listOf(
                ExpectedRow(
                    date = LocalDate.of(2026, 12, 1), commentContains = "Groceries Mart",
                    type = MoneyDirection.SPENT, amount = "1500.00",
                ),
            ),
        ),
        PdfLineCase(
            name = "pdf line cr marker is income",
            lines = listOf("02/12/2026 SALARY ACME 50,000.00 CR 1,00,000.00"),
            expected = listOf(
                ExpectedRow(
                    date = LocalDate.of(2026, 12, 2), commentContains = "SALARY",
                    type = MoneyDirection.INCOME, amount = "50000.00",
                ),
            ),
        ),
        PdfLineCase(
            name = "pdf balance lines are skipped",
            lines = listOf("Opening Balance 1,00,000.00", "03/12/2026 Groceries 250.00"),
            expected = listOf(
                ExpectedRow(
                    date = LocalDate.of(2026, 12, 3), commentContains = "Groceries",
                    type = MoneyDirection.SPENT, amount = "250.00",
                ),
            ),
        ),
    )
}
