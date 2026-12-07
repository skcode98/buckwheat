package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.util.Date

/**
 * A money movement parsed from a bank/payment notification (Item 1), awaiting explicit
 * user confirmation before it becomes a [Transaction]. Only the parsed fields are stored;
 * the raw notification text is discarded by the parser.
 */
@Entity(
    tableName = "pending_captures",
    indices = [Index(value = ["dedup_key"], unique = true)],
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
) {
    @PrimaryKey(autoGenerate = true) var id: Int = 0
}
