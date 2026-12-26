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

    // Last 4 digits of the bank account/card, used to identify the account in
    // imports and statements. Blank when unknown.
    @ColumnInfo(name = "last4_digits", defaultValue = "")
    val last4Digits: String = "",

    @ColumnInfo(name = "initial_balance")
    val initialBalance: BigDecimal = BigDecimal.ZERO,

    // Credit limit for CARD accounts (zero = not set). Only card accounts show
    // utilisation; other types ignore it.
    @ColumnInfo(name = "credit_limit", defaultValue = "0")
    val creditLimit: BigDecimal = BigDecimal.ZERO,

    // User-chosen look: icon name from the curated set (blank = derived from type) and a
    // palette index (-1 = derived from the account id, the historical behaviour).
    @ColumnInfo(name = "icon", defaultValue = "")
    val icon: String = "",

    @ColumnInfo(name = "color", defaultValue = "-1")
    val color: Int = -1,

    @ColumnInfo(name = "archived")
    val archived: Boolean = false,

    // Pinned default account (user-chosen in Accounts). Null-account legacy rows and
    // new spends resolve here first; falls back to the lowest-id account when unset.
    @ColumnInfo(name = "is_default", defaultValue = "0")
    val isDefault: Boolean = false,

    @ColumnInfo(name = "created_at")
    val createdAt: Date = Date(),

    @ColumnInfo(name = "bank_group", defaultValue = "") val bankGroup: String = "",
    @ColumnInfo(name = "default_method", defaultValue = "") val defaultMethod: String = "",
    @ColumnInfo(name = "debit_cards", defaultValue = "") val debitCards: String = "",
) {
    @PrimaryKey(autoGenerate = true) var id: Long = 0
}
