package com.danilkinkin.buckwheat.statementimport

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

// Minimal XLSX reader for bank statements. Shared strings + inline strings supported;
// numeric cells returned as plain text (Excel date serials converted by StatementParser).
// No Apache POI dependency. DOM parsing with DOCTYPE/external entities disabled.
object XlsxReader {

    data class SheetTable(
        val name: String,
        val rows: List<List<String>>,
        val date1904: Boolean = false,
    )

    // Back-compat: concatenates all sheets.
    fun read(bytes: ByteArray): List<List<String>> = readSheets(bytes).flatMap { it.rows }

    private const val MAX_ENTRY_BYTES = 20 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 50 * 1024 * 1024

    private fun ZipInputStream.readEntryCapped(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) throw IllegalArgumentException("XLSX entry too large")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    // Per-sheet tables (yearly exports often put one month per sheet). Each sheet is
    // parsed independently so headers/mappings don't bleed across differently shaped sheets.
    fun readSheets(bytes: ByteArray): List<SheetTable> {
        val entries = mutableMapOf<String, ByteArray>()
        var totalBytes = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val data = zip.readEntryCapped(MAX_ENTRY_BYTES)
                    totalBytes += data.size
                    if (totalBytes > MAX_TOTAL_BYTES) {
                        throw IllegalArgumentException("XLSX archive too large")
                    }
                    entries[entry.name] = data
                }
                entry = zip.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) }
            ?: emptyList()
        // Workbook order/names win (sheet10.xml sorts before sheet2.xml lexically, and
        // hidden sheets must not leak data). Fall back to numeric-sort of worksheet parts.
        val refs = parseWorkbookSheets(entries)
        if (refs.isEmpty()) return emptyList()

        val date1904 = parseDate1904(entries)
        return refs.mapNotNull { ref ->
            val bytes = entries[ref.path] ?: return@mapNotNull null
            SheetTable(
                name = ref.name,
                rows = readSheetRows(bytes, sharedStrings),
                date1904 = date1904,
            )
        }
    }

    private data class SheetRef(val name: String, val path: String)

    private fun parseWorkbookSheets(entries: Map<String, ByteArray>): List<SheetRef> {
        val workbook = entries["xl/workbook.xml"] ?: return fallbackSheets(entries)
        val rels = entries["xl/_rels/workbook.xml.rels"]?.let { parseRelationships(it) }
            ?: emptyMap()
        val document = runCatching { parseXml(workbook) }.getOrNull() ?: return fallbackSheets(entries)
        val sheetNodes = document.getElementsByTagName("sheet")
        val refs = mutableListOf<SheetRef>()
        for (i in 0 until sheetNodes.length) {
            val sheet = sheetNodes.item(i) as? Element ?: continue
            val state = sheet.getAttribute("state")
            if (state == "hidden" || state == "veryHidden") continue
            val name = sheet.getAttribute("name").ifBlank { "sheet${refs.size + 1}" }
            val relId = sheet.getAttribute("r:id").ifBlank { sheet.getAttribute("id") }
            val target = rels[relId] ?: continue
            refs += SheetRef(name = name, path = normalizeWorksheetPath(target))
        }
        return refs.ifEmpty { fallbackSheets(entries) }
    }

    // workbookPr date1904="1" selects the 1904 date system; serial base differs by ~4 years.
    private fun parseDate1904(entries: Map<String, ByteArray>): Boolean {
        val workbook = entries["xl/workbook.xml"] ?: return false
        val document = runCatching { parseXml(workbook) }.getOrNull() ?: return false
        val nodes = document.getElementsByTagName("workbookPr")
        for (i in 0 until nodes.length) {
            val node = nodes.item(i) as? Element ?: continue
            val value = node.getAttribute("date1904").trim()
            if (value.equals("1", ignoreCase = true) || value.equals("true", ignoreCase = true)) return true
        }
        return false
    }

    private fun parseRelationships(bytes: ByteArray): Map<String, String> {
        val document = runCatching { parseXml(bytes) }.getOrNull() ?: return emptyMap()
        val nodes = document.getElementsByTagName("Relationship")
        val result = mutableMapOf<String, String>()
        for (i in 0 until nodes.length) {
            val node = nodes.item(i) as? Element ?: continue
            val id = node.getAttribute("Id").ifBlank { node.getAttribute("id") }
            val target = node.getAttribute("Target")
            if (id.isNotBlank() && target.isNotBlank()) result[id] = target
        }
        return result
    }

    private fun normalizeWorksheetPath(target: String): String {
        val clean = target.trim().trimStart('/')
        return when {
            clean.startsWith("xl/") -> clean
            clean.startsWith("worksheets/") -> "xl/$clean"
            else -> "xl/worksheets/${clean.substringAfterLast('/')}"
        }
    }

    private fun fallbackSheets(entries: Map<String, ByteArray>): List<SheetRef> =
        entries.keys
            .filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
            .sortedWith(compareBy<String> { naturalSheetKey(it) }.thenBy { it })
            .map { path ->
                SheetRef(name = path.substringAfterLast('/').removeSuffix(".xml"), path = path)
            }

    // "xl/worksheets/sheet10.xml" -> 10 so numeric order beats lexical order.
    private fun naturalSheetKey(path: String): Int =
        path.substringAfterLast('/').removeSuffix(".xml")
            .filter { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE

    private fun readSheetRows(sheetXml: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val document = parseXml(sheetXml)
        val rows = mutableListOf<List<String>>()
        val rowNodes = document.getElementsByTagName("row")
        var totalCells = 0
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
                val value = cellText(cellElement, sharedStrings)
                if (value.isNotBlank()) cells[column] = value
            }
            val width = (cells.keys.maxOrNull() ?: -1) + 1
            totalCells += width
            require(totalCells <= 2_000_000)
            if (width == 0) continue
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
        require(letters.length <= 3 && letters.all { it.uppercaseChar() in 'A'..'Z' })
        var result = 0
        for (ch in letters) {
            result = result * 26 + (ch.uppercaseChar() - 'A' + 1)
        }
        require(result in 1..16384)
        return result - 1
    }
}
