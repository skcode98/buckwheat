package com.danilkinkin.buckwheat.billbreakdown.ocr

import android.content.Context
import com.danilkinkin.buckwheat.ai.AiRouterResult
import com.danilkinkin.buckwheat.ai.callAi
import com.danilkinkin.buckwheat.screenshotimport.redactSensitiveText
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

private const val MAX_CLOUD_TEXT = 5000

// Redacted cloud extraction for weak OCR. Sends only redacted OCR text, never
// the image, a file path or raw receipt identifiers. callAi already respects
// the AI Intelligence master toggle and provider routing.
class BillCloudAiParser @Inject constructor(
    @ApplicationContext private val context: Context,
) : BillAiParser {
    override suspend fun parse(ocrText: String): BillAiParseResult {
        val redacted = redactSensitiveText(ocrText).take(MAX_CLOUD_TEXT)
        if (redacted.isBlank()) return BillAiParseResult(null)
        return when (
            val result = callAi(
                context,
                BILL_AI_SYSTEM_PROMPT,
                "Receipt text:\n$redacted",
            )
        ) {
            is AiRouterResult.Success -> BillAiParseResult(parseBillAiJson(result.text, redacted))
            is AiRouterResult.Failure -> BillAiParseResult(null, result.message)
            AiRouterResult.NotConfigured -> BillAiParseResult(null)
        }
    }
}
