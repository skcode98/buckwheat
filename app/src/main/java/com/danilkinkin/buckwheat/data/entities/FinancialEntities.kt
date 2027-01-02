package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.util.Date

enum class TransactionStatus {
    PENDING,
    VOIDED,
    RECONCILED,
    UNRECONCILED,
}

/** Pending and voided rows are hidden from balances, budgets, analytics and default lists. */
val TransactionStatus?.countsForStats: Boolean
    get() = this != TransactionStatus.PENDING && this != TransactionStatus.VOIDED

enum class DebtDirection { BORROWED, LENT }

@Entity(tableName = "debts", indices = [Index("direction", "opened_at")])
data class DebtEntity(
    val name: String,
    val direction: DebtDirection,
    @ColumnInfo(name = "initial_amount") val initialAmount: BigDecimal,
    val currency: String = "",
    @ColumnInfo(name = "opened_at") val openedAt: Date = Date(),
    @ColumnInfo(name = "closed_at") val closedAt: Date? = null,
    val note: String? = null,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
)

enum class AssetType { CASH, PROPERTY, VEHICLE, ELECTRONICS, JEWELLERY, OTHER }

@Entity(tableName = "assets", indices = [Index("linked_debt_id"), Index("archived")])
data class AssetEntity(
    val name: String,
    val type: AssetType = AssetType.OTHER,
    @ColumnInfo(name = "initial_value") val initialValue: BigDecimal,
    @ColumnInfo(name = "acquired_at") val acquiredAt: Date = Date(),
    @ColumnInfo(name = "linked_debt_id") val linkedDebtId: Long? = null,
    val note: String? = null,
    val archived: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Date = Date(),
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
)

@Entity(
    tableName = "asset_valuations",
    indices = [Index("asset_id", "date")],
)
data class AssetValuationEntity(
    @ColumnInfo(name = "asset_id") val assetId: Long,
    val date: Date,
    val value: BigDecimal,
    val note: String? = null,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
)

@Entity(tableName = "saved_transaction_filters", indices = [Index(value = ["name"], unique = true)])
data class SavedTransactionFilter(
    val name: String,
    @ColumnInfo(name = "spec_json") val specJson: String,
    @ColumnInfo(name = "spec_version", defaultValue = "1") val specVersion: Int = 1,
    @ColumnInfo(name = "sort_order", defaultValue = "0") val sortOrder: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: Date = Date(),
    @ColumnInfo(name = "updated_at") val updatedAt: Date = Date(),
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
)
