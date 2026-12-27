package com.danilkinkin.buckwheat.statementimport

import org.junit.Assert.assertEquals
import com.danilkinkin.buckwheat.parser.StatementParser
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Test

class XlsxRoundTripTest {

    // Minimal hand-built .xlsx (shared strings + one sheet) so the reader is tested
    // against independently-shaped bytes, not only against our own writer's output.
    private fun buildFixtureXlsx(): ByteArray {
        val sharedStrings = """
            <?xml version="1.0" encoding="UTF-8"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="6" uniqueCount="6">
            <si><t>Date</t></si><si><t>Description</t></si><si><t>Debit</t></si>
            <si><t>Credit</t></si><si><t>COFFEE SHOP</t></si><si><t>SALARY</t></si>
            </sst>
        """.trimIndent()
        val sheet = """
            <?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>
            <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c><c r="C1" t="s"><v>2</v></c><c r="D1" t="s"><v>3</v></c></row>
            <row r="2"><c r="A2"><v>45658</v></c><c r="B2" t="s"><v>4</v></c><c r="C2"><v>250.00</v></c></row>
            <row r="3"><c r="A3"><v>45659</v></c><c r="B3" t="s"><v>5</v></c><c r="D3"><v>50000.00</v></c></row>
            </sheetData></worksheet>
        """.trimIndent()

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zip.write(sharedStrings.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write(sheet.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    @Test
    fun sameStatementPreviewsIdenticallyAcrossFormats() {
        val excel = XlsxReader.read(buildFixtureXlsx())
        val csv = StatementParser.splitCsv(
            "Date,Description,Debit,Credit\n2025-01-01,COFFEE SHOP,250.00,\n2025-01-02,SALARY,,50000.00"
        )
        // Simulate OCR cells with independent positions and no placeholder for empty fields.
        val pdf = alignPdfColumns(csv.map { row ->
            row.mapIndexedNotNull { index, cell ->
                if (cell.isBlank()) null else PdfColumn(cell, 100 + index * 200)
            }
        })
        val expected = StatementParser.parseTable(excel)
        assertEquals(2, expected.rows.size)
        assertEquals(expected, StatementParser.parseTable(csv))
        assertEquals(expected, StatementParser.parseTable(pdf))
    }

    @Test
    fun readerParsesSharedStringsAndNumericCells() {
        val table = XlsxReader.read(buildFixtureXlsx())

        val result = com.danilkinkin.buckwheat.parser.StatementParser.parseTable(table)

        // Serials 45658/45659 land in the date column as shared-string indices resolved
        // to plain numbers by the fixture, exercising the serial-date path end to end.
        assertEquals(2, result.rows.size)
        assertEquals("COFFEE SHOP", result.rows[0].comment)
        assertEquals(com.danilkinkin.buckwheat.parser.MoneyDirection.SPENT, result.rows[0].type)
        assertEquals(0, BigDecimal("250.00").compareTo(result.rows[0].amount))
        assertEquals("SALARY", result.rows[1].comment)
    }

    private fun inlineSheet(values: List<String>): String =
        "<worksheet><sheetData><row r=\"1\">" +
            values.mapIndexed { i, v ->
                val col = ('A' + i).toString()
                "<c r=\"$col$1\" t=\"inlineStr\"><is><t>$v</t></is></c>"
            }.joinToString("") +
            "</row></sheetData></worksheet>"

    @Test
    fun workbookOrderWinsAndHiddenSheetsAreSkipped() {
        val workbook = """
            <?xml version="1.0"?>
            <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
            <sheets>
            <sheet name="Dec" sheetId="2" r:id="rId2"/>
            <sheet name="Nov" sheetId="1" r:id="rId1"/>
            <sheet name="Secret" sheetId="3" state="hidden" r:id="rId3"/>
            </sheets></workbook>
        """.trimIndent()
        val rels = """
            <?xml version="1.0"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
            <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
            <Relationship Id="rId2" Target="worksheets/sheet2.xml"/>
            <Relationship Id="rId3" Target="worksheets/sheet3.xml"/>
            </Relationships>
        """.trimIndent()

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun entry(name: String, body: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry("xl/workbook.xml", workbook)
            entry("xl/_rels/workbook.xml.rels", rels)
            entry("xl/worksheets/sheet1.xml", inlineSheet(listOf("NOV-ROW")))
            entry("xl/worksheets/sheet2.xml", inlineSheet(listOf("DEC-ROW")))
            entry("xl/worksheets/sheet3.xml", inlineSheet(listOf("SECRET-ROW")))
        }

        val sheets = XlsxReader.readSheets(out.toByteArray())

        // Workbook order (Dec before Nov), real names, hidden sheet excluded: the old
        // lexical file sort put sheet1/sheet10/sheet2 first and leaked hidden data.
        assertEquals(listOf("Dec", "Nov"), sheets.map { it.name })
        assertEquals(listOf("DEC-ROW"), sheets[0].rows.flatten())
        assertEquals(listOf("NOV-ROW"), sheets[1].rows.flatten())
    }

    @Test
    fun writerOutputReadsBackThroughReader() {
        val bytes = XlsxWriter.buildXlsx(
            sheetName = "Report",
            rows = listOf(
                listOf(XlsxWriter.Cell.Text("Date"), XlsxWriter.Cell.Text("Amount")),
                listOf(XlsxWriter.Cell.Text("2026-01-12"), XlsxWriter.Cell.Number(java.math.BigDecimal("42.50"))),
            ),
        )

        val table = XlsxReader.read(bytes)

        assertEquals(2, table.size)
        assertEquals(listOf("Date", "Amount"), table[0])
        assertEquals(listOf("2026-01-12", "42.50"), table[1])
    }
}
