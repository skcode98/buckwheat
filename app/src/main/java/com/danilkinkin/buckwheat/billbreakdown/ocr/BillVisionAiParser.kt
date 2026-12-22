package com.danilkinkin.buckwheat.billbreakdown.ocr

import android.content.Context
import android.net.Uri
import com.danilkinkin.buckwheat.ai.AiBackendConfig
import com.danilkinkin.buckwheat.ai.maskReceiptImages
import com.danilkinkin.buckwheat.ai.networkFailureMessage
import com.danilkinkin.buckwheat.ai.receiptEndpoint
import com.danilkinkin.buckwheat.ai.receiptModel
import com.danilkinkin.buckwheat.ai.sendReceiptPreviewResult
import com.danilkinkin.buckwheat.screenshotimport.allowReceiptPrice
import com.danilkinkin.buckwheat.screenshotimport.allowReceiptRow
import com.danilkinkin.buckwheat.screenshotimport.scanReceipt
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.util.isNetworkAvailable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import javax.inject.Inject

// Seam over the online vision OCR (Gemini or HomAIe) so the scanner can be
// tested with a fake.
fun interface BillVisionAiParser {
    suspend fun parse(imageUri: Uri): BillAiParseResult
}

internal fun shouldUseGeminiVision(online: Boolean, hasKey: Boolean): Boolean = online && hasKey

// Online OCR via Gemini: runs the on-device recognizer once more only to build
// the bounded JPEG preview - masked to the price rows unless the user turned
// masking off in AI settings - then sends it with the structured JSON contract.
// The saved Gemini key from Voice AI settings is reused. Offline, or without a
// key, this quietly does nothing and the fallback chain continues.
class BillGeminiVisionParser @Inject constructor(
    @ApplicationContext private val context: Context,
) : BillVisionAiParser {
    override suspend fun parse(imageUri: Uri): BillAiParseResult {
        val approved = receiptEndpoint(context, direct = true) ?: return BillAiParseResult(null)
        val key = approved.apiKey
        if (!shouldUseGeminiVision(isNetworkAvailable(context), hasKey = key.isNotBlank())) {
            return BillAiParseResult(null)
        }
        return recognizeWithVision(context, imageUri, approved, model = approved.model, googleKey = key)
    }
}

// Second step of the shared image flow: the same JPEG contract sent to the
// HomAIe backend configured in Voice AI settings. Runs only when Gemini could
// not produce a result.
class BillHomaieVisionParser @Inject constructor(
    @ApplicationContext private val context: Context,
) : BillVisionAiParser {
    override suspend fun parse(imageUri: Uri): BillAiParseResult {
        val approved = receiptEndpoint(context, direct = false) ?: return BillAiParseResult(null)
        if (!isNetworkAvailable(context) || approved.apiKey.isBlank()) {
            return BillAiParseResult(null)
        }
        val model = receiptModel(approved) ?: approved.model
        return recognizeWithVision(context, imageUri, approved, model, googleKey = null)
    }
}

private suspend fun recognizeWithVision(
    context: Context,
    imageUri: Uri,
    approved: AiBackendConfig,
    model: String,
    googleKey: String?,
): BillAiParseResult {
    val maskImage = maskReceiptImages(context.settingsDataStore.data.first())
    val jpeg = try {
        scanReceipt(context, imageUri, ::allowReceiptRow, ::allowReceiptPrice, maskImage).third
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    } ?: return BillAiParseResult(null)

    val outcome = try {
        sendReceiptPreviewResult(context, approved, model, jpeg, BILL_AI_SYSTEM_PROMPT, googleKey)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Name the transport failure instead of a bare exception class.
        return BillAiParseResult(null, error = networkFailureMessage(e))
    }

    val reply = outcome.text
        ?: return BillAiParseResult(null, error = outcome.error ?: "The AI returned no reply.")
    return BillAiParseResult(parseBillAiJson(reply))
}
