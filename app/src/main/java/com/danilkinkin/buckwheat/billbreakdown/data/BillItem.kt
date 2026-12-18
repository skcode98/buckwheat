package com.danilkinkin.buckwheat.billbreakdown.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.util.Date

// Child rows of BillDetail only: items are never transactions and never touch the
// parent Transaction amount. `category` mirrors Transaction.category (name string),
// so backup/restore and category renames behave exactly like existing transactions.
@Entity(
    tableName = "bill_items",
    foreignKeys = [
        ForeignKey(
            entity = BillDetail::class,
            parentColumns = ["id"],
            childColumns = ["bill_detail_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("bill_detail_id"), Index("item_name"), Index("category")],
)
data class BillItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "bill_detail_id") val billDetailId: Long,
    @ColumnInfo(name = "item_name") val itemName: String,
    val category: String? = null,
    val quantity: BigDecimal = BigDecimal.ONE,
    @ColumnInfo(name = "unit_price") val unitPrice: BigDecimal,
    @ColumnInfo(name = "line_total") val lineTotal: BigDecimal,
    @ColumnInfo(name = "confidence_score") val confidenceScore: Double = 1.0,
    @ColumnInfo(name = "is_edited") val isEdited: Boolean = false,
    val position: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: Date = Date(),
)
