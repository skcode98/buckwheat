package com.danilkinkin.buckwheat.screenshotimport

import com.danilkinkin.buckwheat.ui.PrimaryAction
import com.danilkinkin.buckwheat.base.SheetHeading

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.core.content.FileProvider
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.foundation.horizontalScroll
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.ai.maskReceiptImages
import com.danilkinkin.buckwheat.base.ErrorState
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.util.parsePositiveMoney
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class ImportStage { IDLE, PROCESSING, REVIEW, DONE, ERROR }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenshotImportSheet(
    spendsViewModel: SpendsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    var stage by remember { mutableStateOf(ImportStage.IDLE) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var aiError by remember { mutableStateOf<String?>(null) }
    var usedAi by remember { mutableStateOf(false) }
    var usedLocalAi by remember { mutableStateOf(false) }
    var captureUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var captureFile by remember { mutableStateOf<File?>(null) }
    val drafts = remember { mutableStateListOf<ScreenshotSpendDraft>() }
    var currentIndex by remember { mutableIntStateOf(0) }
    var committedCount by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var accountId by remember { mutableStateOf<Long?>(null) }
    val accounts by spendsViewModel.accounts.collectAsStateWithLifecycle()
    val multiple by spendsViewModel.multiAccountEnabled.collectAsStateWithLifecycle()
    val target = accountId?.takeIf { id -> accounts.any { it.id == id } }
        ?: com.danilkinkin.buckwheat.accounts.AccountBalances.defaultAccountId(accounts)
    var preview by remember { mutableStateOf<ByteArray?>(null) }
    var maskImages by remember { mutableStateOf(true) }
    var otherReading by remember { mutableStateOf<List<ScreenshotSpendDraft>>(emptyList()) }
    var showVision by remember { mutableStateOf(false) }
    var directGoogle by remember { mutableStateOf(false) }
    var geminiEnabled by remember { mutableStateOf(false) }
    var usedVision by remember { mutableStateOf(false) }
    var usedDirectVision by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        maskImages = maskReceiptImages(context.settingsDataStore.data.first())
    }

    fun resetToIdle() {
        directGoogle = false
        geminiEnabled = false
        preview = null
        otherReading = emptyList()
        showVision = false
        usedVision = false
        usedDirectVision = false
        stage = ImportStage.IDLE
        statusMessage = null
        errorMessage = null
        aiError = null
        usedAi = false
        usedLocalAi = false
        drafts.clear()
        currentIndex = 0
        committedCount = 0
    }

    fun handleParsed(outcome: ScreenshotParseOutcome) {
        errorMessage = null
        aiError = outcome.aiError
        usedAi = outcome.usedAi
        usedLocalAi = outcome.usedLocalAi
        drafts.clear()
        drafts.addAll(outcome.drafts)
        currentIndex = 0
        committedCount = 0
        stage = if (drafts.isEmpty()) ImportStage.ERROR else ImportStage.REVIEW
        if (drafts.isEmpty()) {
            errorMessage = context.getString(R.string.screenshot_import_no_records)
        }
    }

    suspend fun readReceipt(uri: android.net.Uri) {
        maskImages = maskReceiptImages(context.settingsDataStore.data.first())
        val (first, second, previewImage) =
            scanReceipt(context, uri, ::allowReceiptRow, ::allowReceiptPrice, maskImages)
        statusMessage = context.getString(R.string.screenshot_import_parsing)
        val (outcome, alternate) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val initial = parseScreenshotDraftsLocally(first)
            val enhanced = parseScreenshotDraftsLocally(second)
            val chosen = if (initial.isEmpty() && enhanced.isNotEmpty()) second else first
            val parsed = parseScreenshotSpendRecords(context, chosen)
            val alternative = if (ocrReadingsDiffer(initial, enhanced)) enhanced else emptyList()
            parsed to alternative
        }
        preview = previewImage
        otherReading = alternate
        handleParsed(outcome)
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            stage = ImportStage.PROCESSING
            statusMessage = context.getString(R.string.screenshot_import_extracting)
            errorMessage = null
            try {
                readReceipt(uri)
            } catch (e: Exception) {
                stage = ImportStage.ERROR
                errorMessage = context.getString(R.string.screenshot_import_ocr_failed)
            } finally {
                statusMessage = null
            }
        }
    }

    // Full-res capture via TakePicture (was TakePicturePreview: low-res thumbnail
    // bitmap made OCR blurry/unreadable on payment screenshots).
    val captureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success: Boolean ->
        val uri = captureUri
        val file = captureFile
        captureUri = null
        captureFile = null
        if (!success || uri == null) {
            file?.delete()
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            stage = ImportStage.PROCESSING
            statusMessage = context.getString(R.string.screenshot_import_extracting)
            errorMessage = null
            try {
                readReceipt(uri)
            } catch (e: Exception) {
                stage = ImportStage.ERROR
                errorMessage = context.getString(R.string.screenshot_import_ocr_failed)
            } finally {
                file?.delete()
                statusMessage = null
            }
        }
    }

    val receipt = preview
    if (geminiEnabled && showVision && receipt != null && committedCount == 0) {
        ReceiptVisionDialog(
            jpeg = receipt,
            direct = directGoogle,
            masked = maskImages,
            localRows = drafts.toList(),
            onClose = { showVision = false },
            onUse = { proposed ->
                showVision = false
                usedVision = true
                usedDirectVision = directGoogle
                otherReading = emptyList()
                handleParsed(ScreenshotParseOutcome(proposed, usedAi = true))
            },
        )
    }

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.screenshot_import_title))

            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = navigationBarHeight),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (saving) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.import_saving))
                    return@Column
                }
                if ((stage == ImportStage.REVIEW || stage == ImportStage.ERROR) && committedCount == 0) {
                    if (otherReading.isNotEmpty()) {
                        Text(stringResource(R.string.ocr_disagreement, otherReading.joinToString(", ") { it.amountText }),
                            color = MaterialTheme.colorScheme.error)
                        OutlinedButton(onClick = {
                            val previous = drafts.toList()
                            handleParsed(ScreenshotParseOutcome(otherReading))
                            otherReading = previous
                            usedVision = false
                        }) { Text(stringResource(R.string.ocr_switch)) }
                    }
                    if (receipt != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.vision_enable), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text(
                                    stringResource(
                                        if (maskImages) R.string.vision_enable_note
                                        else R.string.vision_enable_note_unmasked
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            androidx.compose.material3.Switch(
                                checked = geminiEnabled,
                                onCheckedChange = { geminiEnabled = it },
                                modifier = Modifier.semantics { contentDescription = context.getString(R.string.vision_enable) },
                            )
                        }
                        if (geminiEnabled) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                androidx.compose.material3.FilterChip(
                                    selected = !directGoogle, onClick = { directGoogle = false },
                                    label = { Text(stringResource(R.string.vision_cloud_ai)) },
                                )
                                androidx.compose.material3.FilterChip(
                                    selected = directGoogle, onClick = { directGoogle = true },
                                    label = { Text(stringResource(R.string.vision_direct)) },
                                )
                            }
                            OutlinedButton(
                                onClick = { showVision = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.vision_retry)) }
                        }
                    } else {
                        Text(stringResource(R.string.vision_unavailable), style = MaterialTheme.typography.bodySmall)
                    }
                }
                when (stage) {
                    ImportStage.IDLE -> {
                        Text(
                            text = stringResource(
                                if (maskImages) R.string.screenshot_import_description
                                else R.string.screenshot_import_description_unmasked
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        PrimaryAction(
                            onClick = { pickImageLauncher.launch("image/*") },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.screenshot_import_pick))
                        }
                        OutlinedButton(
                            onClick = {
                                val file = File(
                                    context.cacheDir,
                                    "screenshot_capture_${System.currentTimeMillis()}.jpg",
                                )
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    context.packageName + ".fileprovider",
                                    file,
                                )
                                captureFile = file
                                captureUri = uri
                                captureLauncher.launch(uri)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.screenshot_import_capture))
                        }
                    }

                    ImportStage.PROCESSING -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator()
                            Text(statusMessage ?: stringResource(R.string.screenshot_import_processing))
                        }
                    }

                    ImportStage.REVIEW -> {
                        if (drafts.isEmpty()) {
                            stage = ImportStage.DONE
                        } else {
                            val safeIndex = currentIndex.coerceIn(0, drafts.lastIndex)
                            if (safeIndex != currentIndex) currentIndex = safeIndex
                            val draft = drafts[safeIndex]

                            Text(
                                text = stringResource(
                                    R.string.screenshot_import_progress,
                                    safeIndex + 1,
                                    drafts.size,
                                    committedCount,
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )

                            Text(
                                text = stringResource(
                                    when {
                                        usedVision && usedDirectVision ->
                                            if (maskImages) R.string.screenshot_import_gemini_note
                                            else R.string.screenshot_import_gemini_note_unmasked
                                        usedVision ->
                                            if (maskImages) R.string.screenshot_import_cloud_ai_note
                                            else R.string.screenshot_import_cloud_ai_note_unmasked
                                        usedLocalAi -> R.string.screenshot_import_local_ai_note
                                        usedAi -> R.string.screenshot_import_ai_used_note
                                        else -> R.string.screenshot_import_local_note
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (usedVision) {
                                Text(
                                    text = stringResource(R.string.vision_verify),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            aiError?.let { err ->
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                    ),
                                ) {
                                    Text(
                                        text = stringResource(R.string.screenshot_import_ai_note, err),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                            }

                            if (multiple && accounts.isNotEmpty()) {
                                Text(stringResource(R.string.statement_import_account_label))
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    accounts.forEach { account ->
                                        androidx.compose.material3.FilterChip(
                                            selected = target == account.id,
                                            onClick = { accountId = account.id },
                                            label = { Text(account.name) },
                                        )
                                    }
                                }
                            }
                            ScreenshotDraftEditor(
                                draft = draft,
                                onChange = { updated -> drafts[safeIndex] = updated; errorMessage = null },
                            )
                            errorMessage?.let {
                                Text(it, color = MaterialTheme.colorScheme.error)
                            }

                            val commitEnabled = parsePositiveMoney(draft.amountText) != null
                            PrimaryAction(
                                onClick = {
                                    if (saving || drafts.getOrNull(safeIndex)?.id != draft.id) return@PrimaryAction
                                    val amount = parsePositiveMoney(drafts[safeIndex].amountText) ?: return@PrimaryAction
                                    if (amount <= BigDecimal.ZERO) return@PrimaryAction
                                    val current = drafts[safeIndex]
                                    val tx = Transaction(
                                        type = TransactionType.SPENT,
                                        value = amount,
                                        date = current.date,
                                        comment = current.comment.trim(),
                                        accountId = target,
                                    )
                                    // Only drop the draft once the spend is actually saved:
                                    // a blocked rule or a failed write keeps it for retry.
                                    saving = true
                                    spendsViewModel.saveScreenshot(tx) { result ->
                                        saving = false
                                        if (result?.blocked == true || tx.uid <= 0) {
                                            errorMessage = if (result?.blocked == true) {
                                                context.getString(R.string.import_blocked, result.blockedByRuleName)
                                            } else context.getString(R.string.import_save_failed)
                                            return@saveScreenshot
                                        }
                                        errorMessage = null
                                        committedCount += 1
                                        preview = null
                                        otherReading = emptyList()
                                        val index = drafts.indexOf(current)
                                        if (index >= 0) drafts.removeAt(index)
                                        if (drafts.isEmpty()) {
                                            stage = ImportStage.DONE
                                        } else if (currentIndex >= drafts.size) {
                                            currentIndex = drafts.lastIndex
                                        }
                                    }
                                },
                                enabled = commitEnabled,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.screenshot_import_commit)) }
                            OutlinedButton(onClick = {
                                errorMessage = null
                                drafts.removeAt(safeIndex)
                                if (drafts.isEmpty()) {
                                    if (committedCount == 0) resetToIdle() else stage = ImportStage.DONE
                                } else currentIndex = safeIndex.coerceAtMost(drafts.lastIndex)
                            }) { Text(stringResource(R.string.screenshot_import_delete)) }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val insertAt = (safeIndex + 1).coerceAtMost(drafts.size)
                                        drafts.add(
                                            insertAt,
                                            ScreenshotSpendDraft(
                                                amount = BigDecimal.ZERO,
                                                amountText = "",
                                                comment = "",
                                                date = Date(),
                                            )
                                        )
                                        currentIndex = insertAt
                                        errorMessage = null
                                    },
                                    modifier = Modifier.weight(1f),
                                ) { Text(stringResource(R.string.screenshot_import_add_manual)) }

                                if (drafts.size > 1) {
                                    OutlinedButton(
                                        onClick = {
                                            currentIndex = (currentIndex + 1) % drafts.size
                                            errorMessage = null
                                        },
                                        modifier = Modifier.weight(1f),
                                    ) { Text(stringResource(R.string.screenshot_import_next)) }
                                }
                            }
                        }
                    }

                    ImportStage.DONE -> {
                        Text(
                            text = stringResource(R.string.screenshot_import_done, committedCount),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        PrimaryAction(
                            onClick = { resetToIdle() },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.screenshot_import_import_another)) }
                    }

                    ImportStage.ERROR -> {
                        errorMessage?.let {
                            ErrorState(
                                message = it,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(16.dp))
                        }
                        aiError?.let { err ->
                            Text(
                                text = stringResource(R.string.screenshot_import_ai_note, err),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { resetToIdle() },
                                modifier = Modifier.weight(1f),
                            ) { Text(stringResource(R.string.screenshot_import_try_again)) }

                            if (drafts.isEmpty()) {
                                PrimaryAction(
                                    onClick = {
                                        drafts.add(
                                            ScreenshotSpendDraft(
                                                amount = BigDecimal.ZERO,
                                                amountText = "",
                                                comment = "",
                                                date = Date(),
                                            )
                                        )
                                        currentIndex = 0
                                        errorMessage = null
                                        stage = ImportStage.REVIEW
                                    },
                                    modifier = Modifier.weight(1f),
                                ) { Text(stringResource(R.string.screenshot_import_add_manual)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScreenshotDraftEditor(
    draft: ScreenshotSpendDraft,
    onChange: (ScreenshotSpendDraft) -> Unit,
) {
    var showDatePicker by remember(draft.id) { mutableStateOf(false) }
    var showTimePicker by remember(draft.id) { mutableStateOf(false) }

    OutlinedTextField(
        shape = MaterialTheme.shapes.large,
        value = draft.amountText,
        onValueChange = { text ->
            val parsed = parsePositiveMoney(text)
            onChange(
                draft.copy(
                    amountText = text,
                    amount = parsed ?: BigDecimal.ZERO,
                )
            )
        },
        label = { Text(stringResource(R.string.screenshot_import_amount)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        isError = draft.amountText.isNotBlank() && parsePositiveMoney(draft.amountText) == null,
    )

    OutlinedTextField(
        shape = MaterialTheme.shapes.large,
        value = draft.comment,
        onValueChange = { onChange(draft.copy(comment = it)) },
        label = { Text(stringResource(R.string.screenshot_import_comment)) },
        modifier = Modifier.fillMaxWidth(),
    )

    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = { showDatePicker = true },
            modifier = Modifier.weight(1f),
        ) { Text(dateFmt.format(draft.date)) }
        OutlinedButton(
            onClick = { showTimePicker = true },
            modifier = Modifier.weight(1f),
        ) { Text(timeFmt.format(draft.date)) }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = draft.date.time)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val selected = state.selectedDateMillis
                    if (selected != null) {
                        val calCurrent = Calendar.getInstance().apply { time = draft.date }
                        val calNew = Calendar.getInstance().apply { timeInMillis = selected }
                        calCurrent.set(Calendar.YEAR, calNew.get(Calendar.YEAR))
                        calCurrent.set(Calendar.MONTH, calNew.get(Calendar.MONTH))
                        calCurrent.set(Calendar.DAY_OF_MONTH, calNew.get(Calendar.DAY_OF_MONTH))
                        onChange(draft.copy(date = calCurrent.time))
                    }
                    showDatePicker = false
                }) { Text(stringResource(R.string.accept)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        ) {
            DatePicker(state = state)
        }
    }

    if (showTimePicker) {
        val cal = Calendar.getInstance().apply { time = draft.date }
        val state = rememberTimePickerState(
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE),
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    cal.set(Calendar.HOUR_OF_DAY, state.hour)
                    cal.set(Calendar.MINUTE, state.minute)
                    cal.set(Calendar.SECOND, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    onChange(draft.copy(date = cal.time))
                    showTimePicker = false
                }) { Text(stringResource(R.string.accept)) }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            text = { TimePicker(state = state) },
        )
    }
}
