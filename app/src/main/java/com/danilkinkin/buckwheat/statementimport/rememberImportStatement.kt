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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
                    StatementParser.parseTextLines(lines)
                } else {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Could not open statement stream")
                    val isXlsx = bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() ||
                        mime.contains("spreadsheet", ignoreCase = true) ||
                        uri.lastPathSegment?.endsWith(".xlsx", ignoreCase = true) == true
                    if (isXlsx) {
                        StatementParser.parseTable(XlsxReader.read(bytes))
                    } else {
                        StatementParser.parseCsv(bytes.toString(Charsets.UTF_8))
                    }
                }

                withContext(Dispatchers.Main) {
                    if (result.rows.isEmpty()) {
                        appViewModel.showSnackbar(snackbarEmpty)
                    } else {
                        importViewModel.load(result)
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
