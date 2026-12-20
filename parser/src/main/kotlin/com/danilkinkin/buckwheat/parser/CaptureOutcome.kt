package com.danilkinkin.buckwheat.parser

/**
 * Typed result of parsing one notification.
 *
 * [Rejected] carries only a coarse reason, never the notification text, so callers can
 * log or persist the outcome without leaking content.
 */
sealed interface CaptureOutcome {

    data class Parsed(val capture: ParsedCapture) : CaptureOutcome

    data class Rejected(val reason: RejectionReason) : CaptureOutcome
}

/**
 * Why a notification did not become a capture.
 *
 * Reasons are coarse buckets, not excerpts of the text. [OTP_OR_SECRET] must never be
 * persisted (not even as a reason); callers may only keep an in-memory counter for it.
 */
enum class RejectionReason {
    /** OTP/verification text, CVV/PIN/password wording or a full card number. */
    OTP_OR_SECRET,

    /** Failed, declined or otherwise unsuccessful attempt. */
    FAILED,

    /** Pending collect/payment request; money moves only on approval. */
    REQUEST,

    /** Scheduled/upcoming debit that has not happened yet. */
    FUTURE,

    /** Statement/bill summary rather than a transaction. */
    STATEMENT,

    /** Marketing/promotional text. */
    PROMO,

    /** Mandate/autopay setup notice; no money moved. */
    MANDATE,

    /** The alert carried only balance amounts. */
    BALANCE_ONLY,

    /** No usable positive amount. */
    NO_AMOUNT,

    /** Amount present but no spend/income cue (and no explicit sign). */
    NO_DIRECTION,

    /** Package is outside the finance-source allowlist (only when the caller enforces it). */
    UNKNOWN_SOURCE,
}
