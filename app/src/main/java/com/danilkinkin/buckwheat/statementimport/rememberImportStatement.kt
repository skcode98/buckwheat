package com.danilkinkin.buckwheat.statementimport

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.errorForReport
import com.danilkinkin.buckwheat.parser.ColumnMapping
import com.danilkinkin.buckwheat.parser.ParsedStatementRow
import com.danilkinkin.buckwheat.parser.StatementParseResult
import com.danilkinkin.buckwheat.parser.StatementParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// One picked file, fully parsed: the result plus (for CSV/XLSX) the raw table and the
// auto-detected mapping, retained so the preview sheet's Advanced mapping can re-parse.
private data class LoadedStatement(
    val parse: StatementParseResult,
    val table: List<List<String>>?,
    val mapping: ColumnMapping?,
    val isPdf: Boolean,
    val sheetTables: List<List<List<String>>>? = null,
    val sheetDate1904: List<Boolean>? = null,
)

// File-picker entry point for bank statement import (CSV/XLSX). Parses off the main
// thread, then hands the rows to StatementImportViewModel and opens the preview sheet
// where the user picks the target account and confirms. Nothing is imported here.
@Composable
fun rememberImportStatement(
    appViewModel: AppViewModel = hiltViewModel(),
    importViewModel: StatementImportViewModel = hiltViewModel(),
): () -> Unit {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val snackbarFailed = stringResource(R.string.import_csv_failed)
    val snackbarEmpty = stringResource(R.string.statement_import_no_rows)

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult

        coroutineScope.launch(Dispatchers.IO) {
            try {
                val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: ""
                val isPdf = mime.contains("pdf", ignoreCase = true) ||
                    uri.lastPathSegment?.endsWith(".pdf", ignoreCase = true) == true

                val result = if (isPdf) {
                    val lines = extractPdfTextLines(context, uri)
                    LoadedStatement(StatementParser.parseTextLines(lines), null, null, isPdf = true)
                } else {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        val limit = 25 * 1024 * 1024
                        while (true) {
                            val read = stream.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > limit) throw IllegalStateException("Statement file too large")
                            out.write(buffer, 0, read)
                        }
                        out.toByteArray()
                    } ?: throw IllegalStateException("Could not open statement stream")
                    val isXlsx = bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() ||
                        mime.contains("spreadsheet", ignoreCase = true) ||
                        uri.lastPathSegment?.endsWith(".xlsx", ignoreCase = true) == true
                    if (isXlsx) {
                        val sheets = XlsxReader.readSheets(bytes)
                        if (sheets.size <= 1) {
                            val sheet = sheets.firstOrNull()
                            val table = sheet?.rows.orEmpty()
                            val mapping = StatementParser.detectColumns(table)
                            LoadedStatement(
                                StatementParser.parseTable(table, mapping, sheet?.date1904 ?: false),
                                table,
                                mapping,
                                isPdf = false,
                                sheetDate1904 = sheet?.let { listOf(it.date1904) },
                            )
                        } else {
                            // Per-sheet parse (v3): each sheet can have its own header/layout.
                            // Tables retained per sheet so Advanced mapping re-parses per sheet.
                            val rows = mutableListOf<ParsedStatementRow>()
                            var skipped = 0
                            var firstMapping: ColumnMapping? = null
                            sheets.forEachIndexed { index, sheet ->
                                val mapping = StatementParser.detectColumns(sheet.rows)
                                if (index == 0) firstMapping = mapping
                                val parsed = StatementParser.parseTable(sheet.rows, mapping, sheet.date1904)
                                rows += parsed.rows
                                skipped += parsed.skipped
                            }
                            LoadedStatement(
                                StatementParseResult(rows, skipped),
                                table = null,
                                mapping = firstMapping,
                                isPdf = false,
                                sheetTables = sheets.map { it.rows },
                                sheetDate1904 = sheets.map { it.date1904 },
                            )
                        }
                    } else {
                        val table = StatementParser.splitCsv(bytes.toString(Charsets.UTF_8))
                        val mapping = StatementParser.detectColumns(table)
                        LoadedStatement(
                            StatementParser.parseTable(table, mapping),
                            table,
                            mapping,
                            isPdf = false,
                        )
                    }
                }

                withContext(Dispatchers.Main) {
                    // Table imports with zero parsed rows still open the sheet: the
                    // Advanced mapping may rescue headers auto-detection could not read.
                    val looksEmpty = result.parse.rows.isEmpty() &&
                        ((result.table?.size ?: 0) <= 1 || result.isPdf)
                    if (looksEmpty) {
                        appViewModel.showSnackbar(snackbarEmpty)
                    } else {
                        importViewModel.load(
                            result = result.parse,
                            sourceTable = result.table,
                            detectedMapping = result.mapping,
                            isPdf = result.isPdf,
                            sheetTables = result.sheetTables,
                            sheetDate1904 = result.sheetDate1904,
                        )
                        appViewModel.openSheet(PathState(STATEMENT_IMPORT_SHEET))
                    }
                }
            } catch (e: Exception) {
                context.errorForReport = e.stackTraceToString()
                withContext(Dispatchers.Main) {
                    appViewModel.showSnackbar(snackbarFailed)
                }
            }
        }
    }

    return {
        launcher.launch(
            arrayOf(
                "text/csv",
                // Stock Android reports .csv files with this MIME type; without it
                // DocumentsUI greys CSVs out in the picker and they can't be chosen.
                "text/comma-separated-values",
                "text/plain",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/pdf",
            )
        )
    }
}
