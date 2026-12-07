package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.util.*

enum class TransactionType {
    SET_DAILY_BUDGET,
    INCOME,
    SPENT,
    TRANSFER
}

@Entity(
    tableName = "transactions",
    indices = [Index("type", "date"), Index("account_id")]
)
data class Transaction(
    @ColumnInfo(name = "type")
    val type: TransactionType,

    @ColumnInfo(name = "value")
    val value: BigDecimal,

    @ColumnInfo(name = "date")
    val date: Date,

    @ColumnInfo(name = "comment", defaultValue = "")
    val comment: String = "",

    // Predefined spend category (SpendCategory.name) assigned by the AI classifier and shown
    // in analytics only. Null until the classifier runs; display falls back to offline
    // keyword matching (SpendCategorizer.categoryFor).
    @ColumnInfo(name = "category")
    val category: String? = null,

    // Owning account (accounts.id). Null for rows created before multi-account support;
    // those belong to the default account (see AccountBalances).
    @ColumnInfo(name = "account_id")
    val accountId: Long? = null,

    // Destination account for TRANSFER rows (money leaving accountId into this account).
    // Null for every non-transfer row.
    @ColumnInfo(name = "to_account_id")
    val toAccountId: Long? = null,
) {
    @PrimaryKey(autoGenerate = true) var uid: Int = 0
}