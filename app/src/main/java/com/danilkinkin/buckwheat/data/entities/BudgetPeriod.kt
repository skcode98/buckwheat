package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.danilkinkin.buckwheat.data.budget.BUDGET_TYPE_EXPENSE
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_CUSTOM
import com.danilkinkin.buckwheat.data.budget.TRACK_TYPE_ALL
import java.math.BigDecimal
import java.util.Date

@Entity(
    tableName = "budget_periods",
    indices = [Index(name = "index_budget_periods_start_date", value = ["start_date"])],
)
data class BudgetPeriod(
    @ColumnInfo(name = "budget") val budget: BigDecimal,
    @ColumnInfo(name = "start_date") val startDate: Date,
    @ColumnInfo(name = "finish_date") val finishDate: Date,
    @ColumnInfo(name = "actual_finish_date") val actualFinishDate: Date?,
    @ColumnInfo(name = "currency_code") val currencyCode: String,
    @ColumnInfo(name = "total_spent") val totalSpent: BigDecimal,
    // True for month buckets created from out-of-period CSV imports (no budget involved).
    @ColumnInfo(name = "is_imported", defaultValue = "0") val isImported: Boolean = false,
    // Scope snapshot of the plan this period ran under (F11 phase 2). Defaults describe
    // the legacy behavior: custom range, all transactions, expense budget, every account.
    @ColumnInfo(name = "period_type", defaultValue = "CUSTOM") val periodType: String = PERIOD_TYPE_CUSTOM,
    @ColumnInfo(name = "track_type", defaultValue = "ALL") val trackType: String = TRACK_TYPE_ALL,
    @ColumnInfo(name = "budget_type", defaultValue = "EXPENSE") val budgetType: String = BUDGET_TYPE_EXPENSE,
    // CSV of accounts.id; empty = all accounts.
    @ColumnInfo(name = "account_ids", defaultValue = "") val accountIds: String = "",
    @ColumnInfo(name = "paused", defaultValue = "0") val paused: Boolean = false,
) {
    @PrimaryKey(autoGenerate = true) var id: Int = 0
}
