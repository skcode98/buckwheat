package com.danilkinkin.buckwheat.screenshotimport

import com.danilkinkin.buckwheat.ui.PrimaryAction
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.ai.AiBackendConfig
import com.danilkinkin.buckwheat.ai.receiptEndpoint
import com.danilkinkin.buckwheat.ai.receiptModel
import com.danilkinkin.buckwheat.ai.sendReceiptPreview
import com.danilkinkin.buckwheat.base.ImeAwareAlertDialog
import kotlinx.coroutines.launch
import java.net.URI

@Composable
internal fun ReceiptVisionDialog(
    jpeg: ByteArray,
    direct: Boolean,
    masked: Boolean,
    localRows: List<ScreenshotSpendDraft>,
    onClose: () -> Unit,
    onUse: (List<ScreenshotSpendDraft>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val image = remember(jpeg) { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.asImageBitmap() }
    var googleKey by remember { mutableStateOf("") }
    var savedKey by remember { mutableStateOf("") }
    var config by remember { mutableStateOf<AiBackendConfig?>(null) }
    var model by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<VisionReview?>(null) }
    var useTotal by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            val cfg = receiptEndpoint(context, direct)
            config = cfg
            savedKey = if (direct) cfg?.apiKey.orEmpty() else ""
            googleKey = savedKey
            model = cfg?.let { if (direct) it.model else receiptModel(it) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            busy = false
        }
    }
    val endpoint = config
    val selected = model
    val review = result
    ImeAwareAlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = {
            Text(
                stringResource(
                    when {
                        review != null -> R.string.vision_review
                        masked -> R.string.vision_title
                        else -> R.string.vision_title_unmasked
                    }
                ),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            key(review) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when {
                        busy -> CircularProgressIndicator()
                        failed || image == null -> Text(stringResource(R.string.vision_failed))
                        endpoint == null || selected == null -> Text(stringResource(if (direct) R.string.vision_google_setup else R.string.vision_setup))
                        review == null -> {
                            Text(
                                stringResource(
                                    if (masked) R.string.vision_consent else R.string.vision_consent_unmasked,
                                    URI(endpoint.url).authority,
                                    selected,
                                )
                            )
                            if (direct) {
                                OutlinedTextField(
                                    value = googleKey,
                                    onValueChange = { googleKey = it.trim() },
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.vision_key)) },
                                    supportingText = { Text(stringResource(R.string.vision_key_note)) },
                                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                                    ),
                                )
                            }
                            Image(image,
                                stringResource(if (masked) R.string.vision_title else R.string.vision_title_unmasked),
                                Modifier.fillMaxWidth().aspectRatio(image.width.toFloat() / image.height))
                        }
                        else -> {
                            Text(stringResource(R.string.vision_check))
                            if (review.missingDate) Text(stringResource(R.string.vision_date))
                            review.total?.let { Text(stringResource(R.string.vision_total, it.toPlainString())) }
                            if (review.total != null && (review.drafts.size > 1 ||
                                review.drafts.first().amount.compareTo(review.total) != 0)) {
                                val sum = review.drafts.fold(java.math.BigDecimal.ZERO) { subtotal, row -> subtotal + row.amount }
                                Text(stringResource(R.string.vision_items_sum, sum.toPlainString()))
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Checkbox(checked = useTotal, onCheckedChange = { useTotal = it })
                                    Text(stringResource(R.string.vision_total_only))
                                }
                            }
                            if (review.difference?.signum() != 0 && review.difference != null) {
                                Text(stringResource(R.string.vision_mismatch, review.difference.toPlainString()),
                                    color = MaterialTheme.colorScheme.error)
                            }
                            review.drafts.forEach { draft ->
                                if (localRows.none { it.amount.compareTo(draft.amount) == 0 }) {
                                    Text(stringResource(R.string.vision_unconfirmed), color = MaterialTheme.colorScheme.error)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(draft.comment.ifBlank { stringResource(R.string.screenshot_import_amount) },
                                        Modifier.weight(1f))
                                    Text(draft.amountText, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!busy && !failed && endpoint != null && selected != null && image != null) {
                if (review != null) {
                    PrimaryAction(onClick = {
                        val total = review.total
                        if (useTotal && total != null) {
                            onUse(listOf(ScreenshotSpendDraft(
                                amount = total, amountText = total.toPlainString(),
                                comment = "", date = review.drafts.first().date,
                            )))
                        } else onUse(review.drafts)
                    }) { Text(stringResource(R.string.vision_use)) }
                } else {
                    PrimaryAction(enabled = !direct || googleKey.isNotBlank(), onClick = {
                        if (!busy) {
                            busy = true
                            scope.launch {
                                try {
                                    result = sendReceiptPreview(
                                        context, endpoint, selected, jpeg, VISION_INSTRUCTION,
                                        googleKey = if (direct) googleKey else null,
                                    )
                                        ?.let(::parseVisionReview)?.restoreLocalLabels(localRows)
                                    result?.let { parsed ->
                                        val sum = parsed.drafts.fold(java.math.BigDecimal.ZERO) { subtotal, row -> subtotal + row.amount }
                                        useTotal = parsed.total?.compareTo(sum)?.let { it != 0 } == true
                                    }
                                    failed = result == null
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    failed = true
                                } finally {
                                    googleKey = savedKey
                                    busy = false
                                }
                            }
                        }
                    }) { Text(stringResource(if (masked) R.string.vision_send else R.string.vision_send_image)) }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}
