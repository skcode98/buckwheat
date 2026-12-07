package com.danilkinkin.buckwheat.statementimport

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

// Minimal XLSX reader for bank statements: every worksheet is read and concatenated
// (yearly exports often put one month per sheet), shared strings and inline strings
// supported, numeric cells returned as their plain text (Excel date serials are
// converted later by StatementParser). No Apache POI dependency — a statement is a
// simple flat table, and this keeps the APK lean. DOM parsing is used (available on
// Android and the JVM) with DOCTYPE/external entities disabled.
// Repeated per-sheet header rows are tolerated downstream by StatementParser.
object XlsxReader {

    fun read(bytes: ByteArray): List<List<String>> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name] = zip.readBytes()
                }
                entry = zip.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) }
            ?: emptyList()
        val sheetEntries = entries.keys
            .filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
            .sorted()
        if (sheetEntries.isEmpty()) return emptyList()

        val rows = mutableListOf<List<String>>()
        sheetEntries.forEach { sheetEntry ->
            rows += readSheetRows(entries.getValue(sheetEntry), sharedStrings)
        }
        return rows
    }

    private fun readSheetRows(sheetXml: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val document = parseXml(sheetXml)
        val rows = mutableListOf<List<String>>()
        val rowNodes = document.getElementsByTagName("row")
        for (r in 0 until rowNodes.length) {
            val rowElement = rowNodes.item(r) as? Element ?: continue
            val cells = mutableMapOf<Int, String>()
            var nextColumn = 0
            val cellNodes = rowElement.getElementsByTagName("c")
            for (c in 0 until cellNodes.length) {
                val cellElement = cellNodes.item(c) as? Element ?: continue
                val column = cellElement.getAttribute("r")
                    .let { reference -> columnIndex(reference) }
                    ?: nextColumn
                nextColumn = column + 1
                cells[column] = cellText(cellElement, sharedStrings)
            }
            val width = (cells.keys.maxOrNull() ?: -1) + 1
            rows += List(width) { index -> cells[index].orEmpty() }
        }
        return rows
    }

    private fun cellText(cell: Element, sharedStrings: List<String>): String {
        return when (cell.getAttribute("t")) {
            "s" -> {
                val index = childText(cell, "v").trim().toIntOrNull()
                if (index != null && index in sharedStrings.indices) sharedStrings[index] else ""
            }

            "inlineStr" -> {
                val inline = firstChild(cell, "is") ?: return ""
                val textNode = firstChild(inline, "t") ?: return ""
                textNode.textContent.orEmpty()
            }

            "str" -> childText(cell, "v")

            else -> childText(cell, "v")
        }
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val document = parseXml(bytes)
        val items = document.getElementsByTagName("si")
        return (0 until items.length).map { index ->
            val item = items.item(index) as? Element
            // Rich-text runs concatenate their <t> children directly under <si>.
            item?.getElementsByTagName("t")?.let { nodes ->
                buildString {
                    for (n in 0 until nodes.length) append(nodes.item(n).textContent.orEmpty())
                }
            }.orEmpty()
        }
    }

    private fun parseXml(bytes: ByteArray): org.w3c.dom.Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { isXIncludeAware = false }
            runCatching { isExpandEntityReferences = false }
        }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }

    private fun childText(parent: Element, tag: String): String =
        firstChild(parent, tag)?.textContent.orEmpty()

    private fun firstChild(parent: Element, tag: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node is Element && node.tagName == tag) return node
        }
        return null
    }

    // "B12" -> 1, "AA3" -> 26. Returns null for references without leading letters.
    private fun columnIndex(reference: String): Int? {
        val letters = reference.takeWhile { it.isLetter() }
        if (letters.isEmpty()) return null
        var result = 0
        for (ch in letters) {
            result = result * 26 + (ch.uppercaseChar() - 'A' + 1)
        }
        return result - 1
    }
}
