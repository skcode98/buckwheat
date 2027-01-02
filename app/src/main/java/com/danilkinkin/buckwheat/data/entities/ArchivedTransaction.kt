package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.util.Date

@Entity(
    tableName = "archived_transactions",
    foreignKeys = [
        ForeignKey(
            entity = BudgetPeriod::class,
            parentColumns = ["id"],
            childColumns = ["period_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("period_id"), Index("debt_id")]
)
data class ArchivedTransaction(
    @ColumnInfo(name = "period_id") val periodId: Int,
    @ColumnInfo(name = "type") val type: TransactionType,
    @ColumnInfo(name = "value") val value: BigDecimal,
    @ColumnInfo(name = "date") val date: Date,
    @ColumnInfo(name = "comment") val comment: String,
    // Predefined spend category (SpendCategory.name) or a custom category assigned by the
    // offline/AI classifier or a user action, shown in analytics for archived periods. Null
    // until categorized; display falls back to offline keyword matching
    // (SpendCategorizer.categoryFor). categorySource is preserved on archive.
    @ColumnInfo(name = "category") val category: String? = null,
    // Owning account (accounts.id), preserved from the original transaction on archive.
    // Null on rows archived before multi-account support (default account applies).
    @ColumnInfo(name = "account_id") val accountId: Long? = null,
    // Destination account for TRANSFER rows, preserved on archive (null otherwise).
    @ColumnInfo(name = "to_account_id") val toAccountId: Long? = null,
    // Budget-marker flag preserved from the original transaction (see Transaction).
    @ColumnInfo(name = "budget_marker", defaultValue = "0") val isBudgetMarker: Boolean = false,
    // Category lock preserved from the original transaction (see Transaction).
    @ColumnInfo(name = "category_locked", defaultValue = "0") val categoryLocked: Boolean = false,
    // Category provenance preserved from the original transaction (see Transaction).
    @ColumnInfo(name = "category_source") val categorySource: CategorySource? = null,
    @ColumnInfo(name = "payment_method") val paymentMethod: String? = null,
    val note: String? = null,
    // Template provenance preserved on archive (see Transaction).
    @ColumnInfo(name = "recurring_template_id")
    val recurringTemplateId: Int? = null,
    @ColumnInfo(name = "mood_score")
    val moodScore: Int? = null,
    @ColumnInfo(name = "mood_source")
    val moodSource: MoodSource? = null,
    @ColumnInfo(name = "status")
    val status: TransactionStatus? = null,
    @ColumnInfo(name = "debt_id")
    val debtId: Long? = null,
) {
    @PrimaryKey(autoGenerate = true) var uid: Int = 0
}

fun ArchivedTransaction.toTransaction(): Transaction =
    Transaction(
        type = this.type,
        value = this.value,
        date = this.date,
        comment = this.comment,
        note = this.note,
        category = this.category,
        accountId = this.accountId,
        paymentMethod = this.paymentMethod,
        toAccountId = this.toAccountId,
        isBudgetMarker = this.isBudgetMarker,
        categoryLocked = this.categoryLocked,
        categorySource = this.categorySource,
        recurringTemplateId = this.recurringTemplateId,
        moodScore = this.moodScore,
        moodSource = this.moodSource,
        status = this.status,
        debtId = this.debtId,
    ).also { it.uid = this.uid }
