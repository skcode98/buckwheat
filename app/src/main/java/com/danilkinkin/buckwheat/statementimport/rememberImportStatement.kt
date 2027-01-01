package com.danilkinkin.buckwheat.statementimport

import android.net.Uri
import android.content.Context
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import com.danilkinkin.buckwheat.parser.ColumnMapping
import com.danilkinkin.buckwheat.parser.StatementParseResult
import com.danilkinkin.buckwheat.parser.StatementParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// One picked file, fully parsed: the result plus (for CSV/XLSX/PDF) the raw table and the
// auto-detected mapping, retained so the preview sheet's Advanced mapping can re-parse.
private data class LoadedStatement(
    val parse: StatementParseResult,
    val table: List<List<String>>,
    val mapping: ColumnMapping,
    val isPdf: Boolean,
    val sheetNames: List<String> = emptyList(),
    val sheetTables: List<List<List<String>>>? = null,
    val sheetDate1904: List<Boolean>? = null,
    val sourceLines: List<String> = emptyList(),
)

// File-picker entry point for bank statement import (CSV/XLSX/PDF). Parses off the main
// thread, then hands the rows to StatementImportViewModel and opens the preview sheet
// where the user picks the target account and confirms. Nothing is imported here.
@Composable
fun rememberImportStatement(
    appViewModel: AppViewModel = hiltViewModel(),
    importViewModel: StatementImportViewModel = hiltViewModel(),
): () -> Unit {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val busy = remember { mutableStateOf(false) }
    val pageProgress = remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val readJob = remember { mutableStateOf<Job?>(null) }
    if (busy.value) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { readJob.value?.cancel() }) {
                    androidx.compose.material3.Text(stringResource(R.string.cancel))
                }
            },
            title = { androidx.compose.material3.Text(stringResource(R.string.statement_loading), style = androidx.compose.material3.MaterialTheme.typography.titleLarge) },
            text = {
                val progress = pageProgress.value
                androidx.compose.foundation.layout.Column {
                    if (progress != null && progress.second > 0) {
                        androidx.compose.material3.Text(
                            stringResource(R.string.statement_pdf_progress, progress.first, progress.second),
                        )
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { progress.first.toFloat() / progress.second },
                        )
                    } else {
                        androidx.compose.material3.LinearProgressIndicator()
                    }
                }
            },
        )
    }
    val snackbarFailed = stringResource(R.string.statement_read_failed)
    val legacy = stringResource(R.string.statement_xls)
    val snackbarEmpty = stringResource(R.string.statement_import_no_rows)

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult

        busy.value = true
        pageProgress.value = null
        readJob.value = coroutineScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    readStatement(context, uri) { current, total -> pageProgress.value = current to total }
                }
                if (result.table.isEmpty() && result.sourceLines.isEmpty()) {
                    appViewModel.showSnackbar(snackbarEmpty)
                } else {
                    importViewModel.load(
                        result = result.parse,
                        sourceTable = result.table,
                        detectedMapping = result.mapping,
                        isPdf = result.isPdf,
                        sheetNames = result.sheetNames,
                        sheetTables = result.sheetTables,
                        sheetDate1904 = result.sheetDate1904,
                        sourceLines = result.sourceLines,
                    )
                    appViewModel.openSheet(PathState(STATEMENT_IMPORT_SHEET))
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                // User cancelled the read; nothing was imported. Leaf job: swallow.
            } catch (e: Exception) {
                appViewModel.showSnackbar(if (e is LegacyWorkbook) legacy else snackbarFailed)
            } finally {
                busy.value = false
                pageProgress.value = null
                readJob.value = null
            }
        }
    }

    return {
        launcher.launch(
            arrayOf(
                "application/pdf",
                "text/csv",
                // Stock Android reports .csv files with this MIME type; without it
                // DocumentsUI greys CSVs out in the picker and they can't be chosen.
                "text/comma-separated-values",
                "text/plain",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel",
                "application/octet-stream",
            )
        )
    }
}

private class LegacyWorkbook : Exception()

private suspend fun readStatement(
    context: Context,
    uri: Uri,
    progress: (Int, Int) -> Unit = { _, _ -> },
): LoadedStatement {
    val mime = context.contentResolver.getType(uri).orEmpty()
    val signature = context.contentResolver.openInputStream(uri)?.use {
        java.io.DataInputStream(it).readInt()
    }
    val isPdf = signature == 0x25504446 || mime.contains("pdf", ignoreCase = true) ||
        uri.lastPathSegment?.endsWith(".pdf", ignoreCase = true) == true
    if (signature == 0xD0CF11E0.toInt()) throw LegacyWorkbook()
    return if (isPdf) {
        val statement = extractPdfTable(context, uri, progress)
        val table = statement.table
        val mapping = StatementParser.detectColumns(table)
        LoadedStatement(
            StatementParser.parseTable(table, mapping), table, mapping, isPdf = true,
            sourceLines = statement.lines,
        )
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
            val sheets = XlsxReader.readSheets(bytes).filter { it.rows.isNotEmpty() }
            val sheet = sheets.firstOrNull() ?: error("Empty workbook")
            val mapping = StatementParser.detectColumns(sheet.rows)
            LoadedStatement(
                StatementParser.parseTable(sheet.rows, mapping, sheet.date1904),
                table = sheet.rows,
                mapping = mapping,
                isPdf = false,
                sheetNames = sheets.map { it.name },
                sheetTables = sheets.takeIf { it.size > 1 }?.map { it.rows },
                sheetDate1904 = sheets.map { it.date1904 },
            )
        } else {
            val table = StatementParser.splitCsv(statementText(bytes))
            val detected = StatementParser.detectColumns(table)
            val mapping = if (table.firstOrNull()?.map { it.trim().lowercase() } ==
                listOf("amount", "comment", "commit_time")) {
                ColumnMapping(0, 2, 1, 0, positiveIsExpense = true)
            } else detected
            LoadedStatement(
                StatementParser.parseTable(table, mapping),
                table,
                mapping,
                isPdf = false,
            )
        }
    }
}

internal fun statementText(bytes: ByteArray): String {
    val bom = bytes.take(2).map { it.toInt() and 255 }
    val charset = if (bom == listOf(255, 254) || bom == listOf(254, 255)) Charsets.UTF_16 else Charsets.UTF_8
    return bytes.toString(charset).removePrefix("\uFEFF")
}
