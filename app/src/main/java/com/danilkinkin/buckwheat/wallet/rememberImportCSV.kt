package com.danilkinkin.buckwheat.wallet

import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.errorForReport
import com.danilkinkin.buckwheat.parser.defaultSlashDateDayFirst
import com.danilkinkin.buckwheat.parser.detectSlashDateDayFirst
import com.danilkinkin.buckwheat.util.parseAmountToBigDecimal
import kotlinx.coroutines.launch
import org.apache.commons.csv.CSVFormat
import java.io.BufferedReader
import java.io.InputStreamReader
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale

@Composable
fun rememberImportCSV(
    appViewModel: AppViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
): () -> Unit {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val snackBarImportSuccess = stringResource(R.string.import_csv_success)
    val snackBarImportFailed = stringResource(R.string.import_csv_failed)
    val snackBarImportEmpty = stringResource(R.string.import_csv_empty)

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult

        coroutineScope.launch {
            val stream = context.contentResolver.openInputStream(uri)
            if (stream == null) {
                appViewModel.showSnackbar(snackBarImportFailed)
                return@launch
            }
            val reader = BufferedReader(InputStreamReader(stream))
            try {
                reader.mark(1)
                if (reader.read() != '\uFEFF'.code) {
                    reader.reset()
                }

                val parser = CSVFormat.Builder.create()
                    .setHeader("amount", "comment", "commit_time")
                    .setSkipHeaderRecord(true)
                    .setTrim(true)
                    .build()
                    .parse(reader)

                val transactions = mutableListOf<Transaction>()
                val records = parser.toList()
                // Decide dd/MM vs MM/dd from the file itself; the locale only
                // breaks ties, so a US export is not re-dated on an EU device.
                val dayFirst = detectSlashDateDayFirst(
                    records.asSequence().map { it["commit_time"] ?: "" },
                ) ?: defaultSlashDateDayFirst()
                val slashPatterns = if (dayFirst) {
                    listOf("dd/MM/yyyy HH:mm", "dd/MM/yy, h:mm a", "dd/MM/yy HH:mm", "MM/dd/yy, h:mm a")
                } else {
                    listOf("MM/dd/yyyy HH:mm", "MM/dd/yy, h:mm a", "MM/dd/yy HH:mm", "dd/MM/yy, h:mm a")
                }
                // Explicit patterns first: the locale-sensitive SHORT formatter
                // would otherwise win ambiguous dates with the wrong order.
                val dateFormatters = listOf(
                    DateTimeFormatter.ISO_LOCAL_DATE_TIME,
                    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
                ) + slashPatterns.map { DateTimeFormatter.ofPattern(it) } +
                    listOf(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))

                for (record in records) {
                    val amountStr = record["amount"] ?: continue
                    val comment = record["comment"] ?: ""
                    val dateStr = record["commit_time"] ?: continue

                    val amount = parseAmountToBigDecimal(amountStr)
                        ?.setScale(2, RoundingMode.HALF_EVEN)
                        ?: continue

                    // Reject negative amounts - they would create negative spends
                    if (amount <= BigDecimal.ZERO) continue

                    val date = parseDate(dateStr, dateFormatters)
                    if (date == null) continue

                    transactions.add(
                        Transaction(
                            type = TransactionType.SPENT,
                            value = amount,
                            date = date,
                            comment = comment,
                        )
                    )
                }

                if (transactions.isEmpty()) {
                    appViewModel.showSnackbar(snackBarImportEmpty)
                    return@launch
                }

                // Report only what actually happened: the import is asynchronous and
                // returns the number of rows it inserted (0 = all duplicates/skipped).
                spendsViewModel.importTransactions(transactions) { result ->
                    appViewModel.showSnackbar(
                        when {
                            result.isFailure -> snackBarImportFailed
                            result.getOrDefault(0) == 0 -> snackBarImportEmpty
                            else -> snackBarImportSuccess
                        }
                    )
                }
            } catch (e: Exception) {
                context.errorForReport = e.stackTraceToString()
                appViewModel.showSnackbar(snackBarImportFailed)
            } finally {
                runCatching { reader.close() }
            }
        }
    }

    return {
        openDocumentLauncher.launch(arrayOf("text/csv", "text/*", "*/*"))
    }
}

private fun parseDate(
    dateStr: String,
    formatters: List<DateTimeFormatter>,
): Date? {
    for (formatter in formatters) {
        try {
            val localDateTime = LocalDateTime.parse(dateStr.trim(), formatter)
            return Date.from(localDateTime.atZone(java.time.ZoneId.systemDefault()).toInstant())
        } catch (_: DateTimeParseException) {
        }
    }
    return null
}
