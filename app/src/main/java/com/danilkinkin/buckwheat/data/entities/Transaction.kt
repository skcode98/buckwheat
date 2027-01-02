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
    indices = [Index("type", "date"), Index("account_id"), Index("deleted_at"), Index("debt_id")]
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

    // Predefined spend category (SpendCategory.name) or a custom category, persisted by
    // the offline/AI classifier or a user action and shown in analytics. Null until
    // assigned; display falls back to offline keyword matching (SpendCategorizer.categoryFor).
    // categorySource records who assigned it (see below).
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

    // True only for the synthetic INCOME row setBudget() writes to mark the period
    // budget. It is NOT real income: excluded from balances, reports and income
    // totals, and the only rows setBudget/changeBudget may delete or rewrite.
    // (Before DB v23 these rows were indistinguishable from imported salary —
    // editing the budget deleted/overwrote real income. Migration tags rows by
    // their signature: INCOME + blank comment + null account.)
    @ColumnInfo(name = "budget_marker", defaultValue = "0")
    val isBudgetMarker: Boolean = false,

    // Soft-delete tombstone. Removing an expense marks the row instead of deleting it so
    // the undo action can restore the exact same uid (bill_details keeps its logical FK)
    // and the purge job can clean up bills/receipts later. Every normal query filters
    // these out; only restore/purge/bill-cleanup look at them.
    @ColumnInfo(name = "is_deleted", defaultValue = "0")
    val isDeleted: Boolean = false,

    @ColumnInfo(name = "deleted_at")
    val deletedAt: Date? = null,

    // True only when the user set the category explicitly (editor save, bulk dialog,
    // import confirm). AI/keyword assignment leaves it false, and every auto-assignment
    // path must skip locked rows. Backfilled merchant rows stay unlocked.
    @ColumnInfo(name = "category_locked", defaultValue = "0")
    val categoryLocked: Boolean = false,

    // Provenance of `category` (F13). Only USER rows feed merchant memory; null means
    // unknown/legacy (rows written before the column existed).
    @ColumnInfo(name = "category_source")
    val categorySource: CategorySource? = null,
    @ColumnInfo(name = "payment_method") val paymentMethod: String? = null,
    val note: String? = null,
    // Provenance for charges recorded automatically from a recurring template. Null is
    // an ordinary user entry or a legacy row whose origin is unknown; forecast must not
    // guess that a matching date/amount/comment came from a bill.
    @ColumnInfo(name = "recurring_template_id")
    val recurringTemplateId: Int? = null,
    // Experimental mood estimate (1..5, see MoodKind) and its provenance. Null score means
    // not tagged yet; background tagging only fills null/AUTO rows and never replaces a
    // manual choice (moodSource = MANUAL).
    @ColumnInfo(name = "mood_score")
    val moodScore: Int? = null,
    @ColumnInfo(name = "mood_source")
    val moodSource: MoodSource? = null,
    // Null is the legacy/default counted status. PENDING and VOIDED are excluded from
    // balances, budgets, analytics and default lists (see countsForStats).
    @ColumnInfo(name = "status")
    val status: TransactionStatus? = null,
    // Optional debt link. Link/unlink never changes the transaction amount or date.
    @ColumnInfo(name = "debt_id")
    val debtId: Long? = null,
) {
    @PrimaryKey(autoGenerate = true) var uid: Int = 0
}

// Archiving a period keeps a COPY of its rows; the active rows are not deleted. Any
// screen that concatenates active + archived rows therefore counts a row twice. Drop
// archived entries that have a matching active row, comparing as a multiset so that
// genuinely repeated rows (same amount, day and comment) keep their surplus copies.
// Only stable identity fields participate: active rows can gain a note or background
// mood tags after the snapshot was taken, which must not turn the same spend into two.
// Mirrors the local key in AccountBalances.calculate.
fun archivedWithoutActiveCopies(
    active: List<Transaction>,
    archived: List<Transaction>,
): List<Transaction> {
    fun key(tx: Transaction): String = listOf(
        tx.type.name,
        tx.value.stripTrailingZeros().toPlainString(),
        tx.date.time.toString(),
        tx.comment,
        tx.accountId?.toString() ?: "",
        tx.toAccountId?.toString() ?: "",
        tx.isBudgetMarker.toString(),
    ).joinToString("\u0000")

    val remaining = active.groupingBy(::key).eachCount().toMutableMap()
    return archived.filter { tx ->
        val k = key(tx)
        val left = remaining[k] ?: 0
        if (left > 0) {
            remaining[k] = left - 1
            false
        } else {
            true
        }
    }
}
