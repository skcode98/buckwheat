package com.danilkinkin.buckwheat.statementimport

import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// Minimal XLSX writer (no POI): one worksheet of inline strings and numbers inside the
// standard zip/XML parts. Excel, LibreOffice and Google Sheets all open this shape.
// Mirrors XlsxReader so write->read round-trips are unit-testable on the JVM.
object XlsxWriter {

    sealed interface Cell {
        data class Text(val value: String) : Cell
        data class Number(val value: BigDecimal) : Cell
        data object Blank : Cell
    }

    fun buildXlsx(sheetName: String, rows: List<List<Cell>>): ByteArray {
        val sheetXml = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
            append("<sheetData>")
            rows.forEachIndexed { rowIndex, row ->
                append("<row r=\"${rowIndex + 1}\">")
                row.forEachIndexed { columnIndex, cell ->
                    val reference = "${columnLetters(columnIndex)}${rowIndex + 1}"
                    when (cell) {
                        is Cell.Text -> {
                            append("<c r=\"$reference\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                            append(escapeXml(cell.value))
                            append("</t></is></c>")
                        }

                        is Cell.Number -> {
                            append("<c r=\"$reference\"><v>${cell.value.toPlainString()}</v></c>")
                        }

                        Cell.Blank -> append("<c r=\"$reference\"/>")
                    }
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }

        val safeSheetName = escapeXml(sheetName.take(31).ifBlank { "Sheet1" })
        val workbookXml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
            "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
            "<sheets><sheet name=\"$safeSheetName\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>"
        val workbookRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" " +
            "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" " +
            "Target=\"worksheets/sheet1.xml\"/></Relationships>"
        val rootRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" " +
            "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" " +
            "Target=\"xl/workbook.xml\"/></Relationships>"
        val contentTypes = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Override PartName=\"/xl/workbook.xml\" " +
            "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
            "<Override PartName=\"/xl/worksheets/sheet1.xml\" " +
            "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" +
            "</Types>"

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun entry(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry("[Content_Types].xml", contentTypes)
            entry("_rels/.rels", rootRels)
            entry("xl/workbook.xml", workbookXml)
            entry("xl/_rels/workbook.xml.rels", workbookRels)
            entry("xl/worksheets/sheet1.xml", sheetXml)
        }
        return out.toByteArray()
    }

    fun buildPeriodXlsx(report: PeriodReportData): ByteArray {
        val dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)
        fun dateText(date: java.util.Date): String =
            date.toInstant().atZone(java.time.ZoneId.systemDefault()).format(dateFormat)

        val rows = mutableListOf<List<Cell>>()
        rows += listOf(Cell.Text(report.title))
        rows += listOf(
            Cell.Text("Period"),
            Cell.Text("${dateText(report.periodStart)} - ${dateText(report.periodEnd)}"),
        )
        rows += listOf(Cell.Text("Currency"), Cell.Text(report.currencyCode))
        rows += listOf(Cell.Text("Budget"), Cell.Number(report.budget))
        rows += listOf(Cell.Text("Total spent"), Cell.Number(report.totalSpent))
        rows += listOf(Cell.Text("Total income"), Cell.Number(report.totalIncome))
        rows += listOf(Cell.Blank)
        rows += listOf(Cell.Text("Category totals"))
        report.categories.forEach { category ->
            rows += listOf(Cell.Text(category.name), Cell.Number(category.total))
        }
        rows += listOf(Cell.Blank)
        rows += listOf(
            Cell.Text("Date"),
            Cell.Text("Comment"),
            Cell.Text("Type"),
            Cell.Text("Amount"),
            Cell.Text("Category"),
            Cell.Text("Account"),
        )
        report.transactions.forEach { tx ->
            rows += listOf(
                Cell.Text(dateText(tx.date)),
                Cell.Text(tx.comment),
                Cell.Text(tx.type.name),
                Cell.Number(if (tx.type == TransactionType.INCOME) tx.amount else -tx.amount),
                Cell.Text(tx.categoryName.orEmpty()),
                Cell.Text(tx.accountName.orEmpty()),
            )
        }
        return buildXlsx("Period report", rows)
    }

    private fun columnLetters(index: Int): String {
        var remaining = index + 1
        val letters = StringBuilder()
        while (remaining > 0) {
            val offset = (remaining - 1) % 26
            letters.insert(0, 'A' + offset)
            remaining = (remaining - 1) / 26
        }
        return letters.toString()
    }

    private fun escapeXml(text: String): String = buildString {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> {
                    // XML 1.0 forbids most control chars; drop them.
                    if (ch.code >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') append(ch)
                }
            }
        }
    }
}
