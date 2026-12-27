package com.danilkinkin.buckwheat.wallet

import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.export.buildAutoExportFileName
import com.danilkinkin.buckwheat.export.buildPeriodCsv
import com.danilkinkin.buckwheat.util.toLocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun rememberExportCSV(
    appViewModel: AppViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    activityResultRegistryOwner: ActivityResultRegistryOwner? = null,
    selectedFileName: String? = null,
    selectedSpends: List<com.danilkinkin.buckwheat.data.entities.Transaction>? = null,
): () -> Unit {
    if (activityResultRegistryOwner === null) return {}

    var createHistoryFileLauncher: ManagedActivityResultLauncher<String, Uri?>? = null

    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    val startPeriodDate by spendsViewModel.startPeriodDate.collectAsStateWithLifecycle()
    val finishPeriodDate by spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()

    val snackBarExportToCSVSuccess = stringResource(R.string.export_to_csv_success)
    val snackBarExportToCSVFailed = stringResource(R.string.export_to_csv_failed)

    val fileNamePattern = stringResource(R.string.export_to_csv_file_name)

    val fileName = if (finishPeriodDate != null) {
        val finishDate = finishPeriodDate!!
        val fromDate = startPeriodDate.toLocalDate()
        val toDate = LocalDate.now().coerceAtMost(finishDate.toLocalDate())

        buildAutoExportFileName(fileNamePattern, fromDate, toDate)
    } else {
        fileNamePattern.format("?", "?")
    }

    CompositionLocalProvider(
        LocalActivityResultRegistryOwner provides activityResultRegistryOwner
    ) {
        createHistoryFileLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("text/csv")
        ) { uri ->
            if (com.danilkinkin.buckwheat.util.NumberDisplayConfig.maskAmounts) return@rememberLauncherForActivityResult
            if (uri == null) return@rememberLauncherForActivityResult

            coroutineScope.launch {
                val rows = selectedSpends ?: spendsViewModel.periodSpends.value
                try {
                    withContext(Dispatchers.IO) {
                        val csv = buildPeriodCsv(rows)
                        val stream = context.contentResolver.openOutputStream(uri)
                            ?: throw java.io.IOException()
                        stream.bufferedWriter().use { it.write(csv) }
                    }
                    appViewModel.showSnackbar(snackBarExportToCSVSuccess)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    appViewModel.showSnackbar(snackBarExportToCSVFailed)
                }
            }
        }
    }

    return {
        try {
            if (!com.danilkinkin.buckwheat.util.NumberDisplayConfig.maskAmounts) createHistoryFileLauncher?.launch("${selectedFileName ?: fileName}.csv")
        } catch (_: Exception) {
            appViewModel.showSnackbar(snackBarExportToCSVFailed)
        }
    }
}
