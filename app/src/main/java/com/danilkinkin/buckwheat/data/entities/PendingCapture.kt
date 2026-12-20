package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.util.Date

/**
 * Lifecycle of a [PendingCapture] (F2 tombstone, F3 evidence lifecycle, F15 review).
 * Stored by name in the TEXT `status` column. Terminal states: CONFIRMED, MERGED,
 * DISMISSED, DUPLICATE, FAILED. F15 calls a user-discarded capture DISCARDED - that is
 * the same terminal state as DISMISSED, kept under one name here.
 *
 * Enum values are not part of the Room schema, so new states never need a migration.
 */
enum class CaptureStatus {
    /** Freshly captured, waiting for the user. */
    PENDING,

    /** F15: low confidence or a hard assessment reason - the user should look first. */
    NEEDS_REVIEW,

    /** F15: assessed as safe to confirm quickly. */
    READY,

    /** User confirmed; [PendingCapture.linkedTransactionId] points at the created row. */
    CONFIRMED,

    /** F15 merge: the user merged this into an existing transaction (linked). */
    MERGED,

    /** User discarded it (F15's DISCARDED). Kept as a tombstone so it cannot resurface. */
    DISMISSED,

    /** Dedup/matcher resolved it against an existing transaction (linked). */
    DUPLICATE,

    /** Post-parse pipeline failed; only the parsed fields are kept, never raw text. */
    FAILED,
}

/**
 * A money movement parsed from a bank/payment notification (Item 1), awaiting explicit
 * user confirmation before it becomes a [Transaction]. Only the parsed fields are stored;
 * the raw notification text is discarded by the parser.
 *
 * Resolved rows are tombstoned by [status] instead of hard-deleted, so a re-posted alert
 * cannot resurrect a dismissed capture; retention prunes them later.
 */
@Entity(
    tableName = "pending_captures",
    indices = [
        Index(value = ["dedup_key"], unique = true),
        Index(value = ["status", "detected_at"]),
        Index(value = ["reference"]),
    ],
)
data class PendingCapture(
    @ColumnInfo(name = "package_name")
    val packageName: String,

    @ColumnInfo(name = "amount")
    val amount: BigDecimal,

    @ColumnInfo(name = "type")
    val type: TransactionType,

    @ColumnInfo(name = "merchant")
    val merchant: String,

    @ColumnInfo(name = "currency_code")
    val currencyCode: String? = null,

    @ColumnInfo(name = "detected_at")
    val detectedAt: Date,

    @ColumnInfo(name = "dedup_key")
    val dedupKey: String,

    // Account matched from the notification hint (last-4 digits) or picked by the user in
    // the pending sheet. Null = default account at confirm time.
    @ColumnInfo(name = "account_id")
    val accountId: Long? = null,

    // UPI/UTR reference extracted by the parser (F2). Null when the notification had none.
    @ColumnInfo(name = "reference")
    val reference: String? = null,

    // One-way HMAC fingerprint of the normalized notification text (F2), never the text.
    @ColumnInfo(name = "fingerprint")
    val fingerprint: String? = null,

    // Lifecycle/tombstone state. Terminal rows stay for the retention window.
    @ColumnInfo(name = "status", defaultValue = "PENDING")
    val status: CaptureStatus = CaptureStatus.PENDING,

    // Matcher score 0..1 against a candidate transaction (F2); null until scored.
    @ColumnInfo(name = "merge_score")
    val mergeScore: Double? = null,

    // transactions.uid this capture was confirmed into / merged with / found duplicate of.
    @ColumnInfo(name = "linked_transaction_id")
    val linkedTransactionId: Int? = null,

    // When the row reached a terminal status; null while still open.
    @ColumnInfo(name = "resolved_at")
    val resolvedAt: Date? = null,

    // How many times the same alert re-posted while this row existed (F2 tombstone path).
    @ColumnInfo(name = "repost_count", defaultValue = "0")
    val repostCount: Int = 0,
) {
    @PrimaryKey(autoGenerate = true) var id: Int = 0
}
