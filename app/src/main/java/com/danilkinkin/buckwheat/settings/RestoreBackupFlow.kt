package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.ui.PrimaryAction
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.backup.BackupCrypto
import com.danilkinkin.buckwheat.backup.BackupFailureReason
import com.danilkinkin.buckwheat.backup.BackupMode
import com.danilkinkin.buckwheat.backup.BackupParseResult
import com.danilkinkin.buckwheat.backup.BackupSummary
import com.danilkinkin.buckwheat.backup.BackupTable
import com.danilkinkin.buckwheat.backup.RestoreFailureReason
import com.danilkinkin.buckwheat.backup.RestoreMode
import com.danilkinkin.buckwheat.backup.RestoreResult
import com.danilkinkin.buckwheat.base.ImeAwareAlertDialog
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.errorForReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val RESTORE_MIME_TYPES = arrayOf(
    "application/json",
    "application/octet-stream",
    "text/*",
    "*/*",
)

private val SUMMARY_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

private fun formatSummaryDate(millis: Long): String =
    SUMMARY_DATE_FORMAT.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

/**
 * Shared composable that creates the full restore-from-backup flow:
 * file picker -> (password) -> summary + restore mode -> restore.
 *
 * Returns a lambda to launch the file picker. Call it from any button.
 *
 * Usage:
 * ```
 * val launchRestore = restoreBackupFlow(onRestoreSuccess = { ... })
 * // then in a clickable: launchRestore()
 * ```
 */
@Composable
fun restoreBackupFlow(
    onRestoreSuccess: () -> Unit = {},
    appViewModel: AppViewModel = hiltViewModel(),
    backupRestoreViewModel: BackupRestoreViewModel = hiltViewModel(),
    activityResultRegistryOwner: ActivityResultRegistryOwner? = null,
): () -> Unit {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val snackBarRestoreSuccess = stringResource(R.string.restore_success)
    val snackBarRestorePartial = stringResource(R.string.restore_partial)
    val snackBarRestoreFailed = stringResource(R.string.restore_failed)
    val snackBarRestoreInvalid = stringResource(R.string.restore_invalid)

    var showRestoreConfirm by remember { mutableStateOf(false) }
    var pendingRestoreJson by remember { mutableStateOf<String?>(null) }
    var pendingSummary by remember { mutableStateOf<BackupSummary?>(null) }
    var pendingEncryptedBytes by remember { mutableStateOf<ByteArray?>(null) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var passwordText by remember { mutableStateOf("") }
    var isRestoring by remember { mutableStateOf(false) }
    var restoreMode by remember { mutableStateOf(RestoreMode.REPLACE) }
    var selectedTables by remember { mutableStateOf(BackupTable.entries.toSet()) }

    // Parses + validates only. A bad file is reported with a specific message and
    // never reaches the confirm dialog, so nothing can be written from it.
    fun previewRestore(json: String) {
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) {
                backupRestoreViewModel.previewBackup(json)
            }
            when (result) {
                is BackupParseResult.Success -> {
                    pendingRestoreJson = json
                    pendingSummary = result.summary
                    restoreMode = RestoreMode.REPLACE
                    selectedTables = BackupTable.entries.toSet()
                    showRestoreConfirm = true
                }
                is BackupParseResult.Failure -> {
                    appViewModel.showSnackbar(backupFailureMessage(context, result.reason))
                }
            }
        }
    }

    fun handleSelectedBackup(uri: Uri?) {
        if (uri == null) {
            Log.i("BackupRestore", "Backup picker was cancelled")
            return
        }

        coroutineScope.launch {
            try {
                Log.i("BackupRestore", "Backup file selected; reading content")
                // Reading a possibly large backup file must never run on the main thread,
                // otherwise the UI blocks and the system reports an ANR.
                val bytes = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Unable to open selected backup file")
                    input.use { stream ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        val limit = 50 * 1024 * 1024
                        while (true) {
                            val read = stream.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > limit) throw IllegalStateException("Backup file too large")
                            out.write(buffer, 0, read)
                        }
                        out.toByteArray()
                    }
                }

                if (BackupCrypto.isEncrypted(bytes)) {
                    pendingEncryptedBytes = bytes
                    passwordText = ""
                    showPasswordDialog = true
                } else {
                    previewRestore(bytes.toString(Charsets.UTF_8))
                }
            } catch (e: Exception) {
                Log.e("BackupRestore", "Failed to read selected backup file", e)
                context.errorForReport = e.stackTraceToString()
                appViewModel.showSnackbar(snackBarRestoreFailed)
            }
        }
    }

    var getBackupLauncher: ManagedActivityResultLauncher<String, Uri?>? = null
    var openBackupLauncher: ManagedActivityResultLauncher<Array<String>, Uri?>? = null

    if (activityResultRegistryOwner != null) {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides activityResultRegistryOwner) {
            getBackupLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.GetContent(),
                onResult = ::handleSelectedBackup,
            )
            openBackupLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
                onResult = ::handleSelectedBackup,
            )
        }
    } else {
        getBackupLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent(),
            onResult = ::handleSelectedBackup,
        )
        openBackupLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
            onResult = ::handleSelectedBackup,
        )
    }

    if (showPasswordDialog) {
        ImeAwareAlertDialog(
            onDismissRequest = {
                showPasswordDialog = false
                pendingEncryptedBytes = null
                passwordText = ""
            },
            title = { Text(stringResource(R.string.backup_password_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    value = passwordText,
                    onValueChange = { passwordText = it },
                    label = { Text(stringResource(R.string.backup_password_hint)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            },
            confirmButton = {
                PrimaryAction(
                    onClick = {
                        val bytes = pendingEncryptedBytes ?: return@PrimaryAction
                        coroutineScope.launch {
                            try {
                                val json = withContext(Dispatchers.IO) {
                                    BackupCrypto.decrypt(bytes, passwordText)
                                        .toString(Charsets.UTF_8)
                                }
                                pendingEncryptedBytes = null
                                passwordText = ""
                                showPasswordDialog = false
                                previewRestore(json)
                            } catch (e: Exception) {
                                appViewModel.showSnackbar(snackBarRestoreInvalid)
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.backup_unlock))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPasswordDialog = false
                        pendingEncryptedBytes = null
                        passwordText = ""
                    },
                ) {
                    Text(stringResource(R.string.restore_cancel))
                }
            },
        )
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = {
                if (!isRestoring) {
                    showRestoreConfirm = false
                    pendingRestoreJson = null
                    pendingSummary = null
                }
            },
            title = { Text(stringResource(R.string.restore_confirm_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                if (isRestoring) {
                    CircularProgressIndicator()
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        pendingSummary?.let { BackupSummaryContent(it) }

                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.restore_mode_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        RestoreMode.entries.forEach { mode ->
                            RestoreModeRow(
                                mode = mode,
                                selected = restoreMode,
                                onSelect = { restoreMode = it },
                            )
                        }

                        if (restoreMode == RestoreMode.SELECTIVE) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.restore_selective_title),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            BackupTable.entries.forEach { table ->
                                BackupTableRow(
                                    table = table,
                                    checked = table in selectedTables,
                                    onCheckedChange = { checked ->
                                        selectedTables = if (checked) {
                                            selectedTables + table
                                        } else {
                                            selectedTables - table
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                PrimaryAction(
                    enabled = !isRestoring,
                    onClick = {
                        val json = pendingRestoreJson
                        if (json != null) {
                            isRestoring = true
                            coroutineScope.launch {
                                try {
                                    // JSON parsing, database wipe and re-insert are all heavy;
                                    // keep them off the main thread so the dialog stays responsive.
                                    val result = withContext(Dispatchers.IO) {
                                        backupRestoreViewModel.restoreBackup(
                                            json = json,
                                            mode = restoreMode,
                                            tables = selectedTables,
                                        )
                                    }
                                    showRestoreConfirm = false
                                    pendingRestoreJson = null
                                    pendingSummary = null
                                    isRestoring = false
                                    when (result) {
                                        is RestoreResult.Success -> {
                                            appViewModel.showSnackbar(snackBarRestoreSuccess)
                                            onRestoreSuccess()
                                        }
                                        is RestoreResult.Partial -> {
                                            appViewModel.showSnackbar(snackBarRestorePartial)
                                            onRestoreSuccess()
                                        }
                                        is RestoreResult.Failure -> {
                                            appViewModel.showSnackbar(
                                                restoreFailureMessage(context, result.reason)
                                            )
                                        }
                                    }
                                } catch (e: Exception) {
                                    Log.e("BackupRestore", "Failed to restore backup", e)
                                    context.errorForReport = e.stackTraceToString()
                                    appViewModel.showSnackbar(snackBarRestoreFailed)
                                    isRestoring = false
                                    showRestoreConfirm = false
                                    pendingRestoreJson = null
                                    pendingSummary = null
                                }
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.restore_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isRestoring,
                    onClick = {
                        showRestoreConfirm = false
                        pendingRestoreJson = null
                        pendingSummary = null
                    },
                ) {
                    Text(stringResource(R.string.restore_cancel))
                }
            },
        )
    }

    return {
        Log.i("BackupRestore", "Restore button clicked; launching backup picker")
        try {
            openBackupLauncher?.launch(RESTORE_MIME_TYPES)
                ?: run {
                    Log.e("BackupRestore", "OpenDocument launcher was not registered")
                    appViewModel.showSnackbar(snackBarRestoreFailed)
                }
        } catch (e: Exception) {
            Log.w("BackupRestore", "OpenDocument picker launch failed; trying GetContent", e)
            try {
                getBackupLauncher?.launch("*/*")
                    ?: run {
                        Log.e("BackupRestore", "GetContent launcher was not registered")
                        appViewModel.showSnackbar(snackBarRestoreFailed)
                    }
            } catch (fallbackException: Exception) {
                fallbackException.addSuppressed(e)
                Log.e("BackupRestore", "All backup picker launch attempts failed", fallbackException)
                context.errorForReport = fallbackException.stackTraceToString()
                appViewModel.showSnackbar(snackBarRestoreFailed)
            }
        }
    }
}

// ---------- Summary / mode UI ----------

@Composable
private fun BackupSummaryContent(summary: BackupSummary) {
    val counts = summary.tableCounts
    Column {
        Text(
            text = stringResource(R.string.restore_summary_title),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            stringResource(
                R.string.restore_summary_counts,
                counts[BackupTable.TRANSACTIONS] ?: 0,
                counts[BackupTable.ARCHIVED_TRANSACTIONS] ?: 0,
                counts[BackupTable.ACCOUNTS] ?: 0,
                counts[BackupTable.BILL_DETAILS] ?: 0,
            )
        )
        val periodCount = counts[BackupTable.BUDGET_PERIODS] ?: 0
        val firstPeriodStart = summary.firstPeriodStart
        val lastPeriodFinish = summary.lastPeriodFinish
        if (periodCount > 0 && firstPeriodStart != null && lastPeriodFinish != null) {
            Text(
                stringResource(
                    R.string.restore_summary_periods,
                    periodCount,
                    "${formatSummaryDate(firstPeriodStart)} – " +
                        formatSummaryDate(lastPeriodFinish),
                )
            )
        }
        val firstTransactionAt = summary.firstTransactionAt
        val lastTransactionAt = summary.lastTransactionAt
        if (firstTransactionAt != null && lastTransactionAt != null) {
            Text(
                stringResource(
                    R.string.restore_summary_dates,
                    "${formatSummaryDate(firstTransactionAt)} – " +
                        formatSummaryDate(lastTransactionAt),
                )
            )
        }
        Text(
            stringResource(
                R.string.restore_summary_exported,
                formatSummaryDate(summary.exportedAt),
            )
        )
        Text(
            stringResource(
                R.string.restore_summary_meta,
                summary.formatVersion,
                summary.schemaVersion,
                summary.mode.label(),
            )
        )
        if (summary.accountNames.isNotEmpty()) {
            Text(
                stringResource(
                    R.string.restore_summary_accounts,
                    summary.accountNames.joinToString(", "),
                )
            )
        }
    }
}

@Composable
private fun RestoreModeRow(mode: RestoreMode, selected: RestoreMode, onSelect: (RestoreMode) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect(mode) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected == mode, onClick = { onSelect(mode) })
        Text(mode.label())
    }
}

@Composable
private fun BackupTableRow(table: BackupTable, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(table.label())
    }
}

@Composable
private fun RestoreMode.label(): String = stringResource(
    when (this) {
        RestoreMode.REPLACE -> R.string.restore_mode_replace
        RestoreMode.MERGE -> R.string.restore_mode_merge
        RestoreMode.SELECTIVE -> R.string.restore_mode_selective
    }
)

@Composable
private fun BackupMode.label(): String = stringResource(
    when (this) {
        BackupMode.FULL -> R.string.backup_mode_full
        BackupMode.MASKED -> R.string.backup_mode_masked
        BackupMode.ANONYMOUS -> R.string.backup_mode_anonymous
    }
)

@Composable
private fun BackupTable.label(): String = stringResource(
    when (this) {
        BackupTable.ACCOUNTS -> R.string.backup_table_accounts
        BackupTable.BUDGET_PERIODS -> R.string.backup_table_budget_periods
        BackupTable.ARCHIVED_TRANSACTIONS -> R.string.backup_table_archived
        BackupTable.TRANSACTIONS -> R.string.backup_table_transactions
        BackupTable.BILL_DETAILS -> R.string.backup_table_bills
        BackupTable.BILL_ITEMS -> R.string.backup_table_bill_items
        BackupTable.SAVED_TAGS -> R.string.backup_table_tags
        BackupTable.SAVED_CATEGORIES -> R.string.backup_table_categories
        BackupTable.MERCHANT_RULES -> R.string.backup_table_merchant_rules
        BackupTable.CATEGORY_KEYWORD_RULES -> R.string.backup_table_category_keywords
        BackupTable.RECURRING_TEMPLATES -> R.string.backup_table_recurring
        BackupTable.SAVINGS_GOALS -> R.string.backup_table_goals
        BackupTable.RULES -> R.string.backup_table_rules
        BackupTable.BUDGET_PREFERENCES -> R.string.backup_table_budget_prefs
        BackupTable.SETTINGS_PREFERENCES -> R.string.backup_table_settings_prefs
        BackupTable.BALANCE_SNAPSHOTS -> R.string.backup_table_balance_snapshots
        BackupTable.AGENT_CONVERSATIONS -> R.string.backup_table_agent_chats
        BackupTable.AGENT_MESSAGES -> R.string.backup_table_agent_messages
        BackupTable.AGENT_ARTIFACTS -> R.string.backup_table_agent_artifacts
        BackupTable.RULE_APPLICATIONS -> R.string.backup_table_rule_applications
        BackupTable.BILL_IMAGES -> R.string.backup_table_bill_images
        BackupTable.WIDGET_LAYOUTS -> R.string.backup_table_widget_layouts
        BackupTable.DEBTS -> R.string.backup_table_debts
        BackupTable.ASSETS -> R.string.backup_table_assets
        BackupTable.ASSET_VALUATIONS -> R.string.backup_table_asset_valuations
        BackupTable.SAVED_TRANSACTION_FILTERS -> R.string.backup_table_saved_filters
    }
)

// ---------- Error messages ----------

private fun backupFailureMessage(context: Context, reason: BackupFailureReason): String =
    context.getString(
        when (reason) {
            BackupFailureReason.NOT_BUCKWHEAT -> R.string.restore_not_buckwheat
            BackupFailureReason.FORMAT_TOO_NEW,
            BackupFailureReason.SCHEMA_TOO_NEW -> R.string.restore_from_newer_version
            BackupFailureReason.CHECKSUM_MISMATCH -> R.string.restore_checksum_failed
            BackupFailureReason.MALFORMED_JSON -> R.string.restore_malformed
            BackupFailureReason.MISSING_TABLE -> R.string.restore_missing_table
            BackupFailureReason.INVALID_ROW -> R.string.restore_invalid_row
        }
    )

private fun restoreFailureMessage(context: Context, reason: RestoreFailureReason): String =
    context.getString(
        when (reason) {
            RestoreFailureReason.NOT_BUCKWHEAT -> R.string.restore_not_buckwheat
            RestoreFailureReason.FORMAT_TOO_NEW,
            RestoreFailureReason.SCHEMA_TOO_NEW -> R.string.restore_from_newer_version
            RestoreFailureReason.CHECKSUM_MISMATCH -> R.string.restore_checksum_failed
            RestoreFailureReason.MALFORMED_JSON -> R.string.restore_malformed
            RestoreFailureReason.MISSING_TABLE -> R.string.restore_missing_table
            RestoreFailureReason.INVALID_ROW -> R.string.restore_invalid_row
            RestoreFailureReason.PREFERENCES_FAILED,
            RestoreFailureReason.DATABASE_FAILED -> R.string.restore_database_failed
        }
    )
