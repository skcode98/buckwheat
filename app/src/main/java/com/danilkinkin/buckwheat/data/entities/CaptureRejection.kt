package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Date

/**
 * Metadata-only record of a notification that did not become a [PendingCapture]
 * (F3 unrecognized inbox). Privacy rule: no body, title, text, fingerprint or any other
 * content-derived field - only which app posted it, why it was rejected, when, and the
 * opaque platform notification key so an updated notification can replace the row.
 *
 * Sensitive rejections (OTP/CVV/PIN/card) must not create rows at all; the listener keeps
 * an in-memory counter for those instead.
 */
@Entity(
    tableName = "capture_rejections",
    indices = [
        Index(value = ["detected_at"]),
        Index(value = ["package_name"]),
    ],
)
data class CaptureRejection(
    @ColumnInfo(name = "package_name")
    val packageName: String,

    // Parser reason name (OTP_OR_SECRET, FAILED, REQUEST, ...). A plain string keeps this
    // table decoupled from the parser module's enum.
    @ColumnInfo(name = "reason")
    val reason: String,

    @ColumnInfo(name = "detected_at")
    val detectedAt: Date,

    // Opaque platform notification key - never notification content.
    @ColumnInfo(name = "notification_key")
    val notificationKey: String? = null,

    // Set when the user acknowledges/dismisses the entry; null = still in the inbox.
    @ColumnInfo(name = "resolved_at")
    val resolvedAt: Date? = null,
) {
    @PrimaryKey(autoGenerate = true) var id: Long = 0
}
