package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.util.Date

// A user-confirmed checkpoint of an account's real balance at a point in time
// ("as of <date> the account really held <balance>"). When the latest snapshot exists for
// an account, balance = snapshot balance + movements strictly after snapshot date, so
// old history can no longer drag the account to a bogus minus. Snapshots never create or
// modify transactions - budgets and analytics stay untouched.
@Entity(
    tableName = "balance_snapshots",
    indices = [Index(value = ["account_id"])],
)
data class BalanceSnapshot(
    @ColumnInfo(name = "account_id")
    val accountId: Long,

    @ColumnInfo(name = "balance")
    val balance: BigDecimal,

    // Everything at or before this moment is absorbed into `balance`.
    @ColumnInfo(name = "snapshot_date")
    val date: Date,

    @ColumnInfo(name = "note")
    val note: String = "",

    @ColumnInfo(name = "created_at")
    val createdAt: Date = Date(),
) {
    @PrimaryKey(autoGenerate = true)
    var id: Long = 0
}
