package com.danilkinkin.buckwheat.billbreakdown.ocr

import java.math.BigDecimal
import java.util.Date
import java.util.UUID

// Draft models shared by the OCR parser, the AI fallback parsers and the review UI.
// Nothing here is persisted directly; BillRepository maps an approved draft to rows.
data class BillDraft(
    val merchantName: String?,
    val billDate: Date,
    val extractedTotal: BigDecimal?,
    val subtotal: BigDecimal?,
    val taxTotal: BigDecimal?,
    val discountTotal: BigDecimal?,
    val items: List<BillItemDraft>,
    val warnings: List<BillParseWarning> = emptyList(),
)

data class BillItemDraft(
    val tempId: String = UUID.randomUUID().toString(),
    val itemName: String,
    val quantity: BigDecimal = BigDecimal.ONE,
    val unitPrice: BigDecimal,
    val lineTotal: BigDecimal,
    val suggestedCategory: String? = null,
    val confidenceScore: Double = 1.0,
    val aiAssisted: Boolean = false,
)

enum class BillParseWarning { NO_ITEMS, NO_TOTAL, NO_DATE, NO_MERCHANT, AMBIGUOUS_PRICE, ITEM_SUM_MISMATCH }

enum class BillScanSource { RULES, LOCAL_AI, CLOUD_AI, MIXED, FAILED }

data class BillScanOutcome(
    val draft: BillDraft?,
    val source: BillScanSource,
    val warnings: List<BillParseWarning> = draft?.warnings.orEmpty(),
    val aiError: String? = null,
)
