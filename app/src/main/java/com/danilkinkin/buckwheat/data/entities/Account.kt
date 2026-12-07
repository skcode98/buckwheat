package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.util.Date

enum class AccountType {
    CASH, BANK, CARD, WALLET, OTHER
}

// One money account (cash, bank account, card, wallet...). Transactions point at an
// account via Transaction.accountId; null means the legacy default account (the first
// account ever created, seeded by migration 19→20). Archiving hides the account from
// pickers but keeps its transactions and balance history intact.
@Entity(tableName = "accounts")
data class Account(
    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "type")
    val type: AccountType,

    @ColumnInfo(name = "currency_code")
    val currencyCode: String = "",

    @ColumnInfo(name = "initial_balance")
    val initialBalance: BigDecimal = BigDecimal.ZERO,

    @ColumnInfo(name = "archived")
    val archived: Boolean = false,

    @ColumnInfo(name = "created_at")
    val createdAt: Date = Date(),
) {
    @PrimaryKey(autoGenerate = true) var id: Long = 0
}
