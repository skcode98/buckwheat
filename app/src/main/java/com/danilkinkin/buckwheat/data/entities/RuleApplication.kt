package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Date

/**
 * Audit row for one rule that ran on a transaction (F9).
 *
 * [ruleId] is a logical reference only - no SQLite FK - because a rule (or a
 * template) may be deleted without losing the automation history.
 * [transactionUid] is nullable and [transactionSignature] is authoritative:
 * editSpent deletes and reinserts the row with a new uid, so undo is offered
 * only while the current row still matches the stored signature.
 */
@Entity(
    tableName = "rule_applications",
    indices = [
        Index(value = ["rule_id"]),
        Index(value = ["transaction_uid"]),
        Index(value = ["applied_at"]),
    ],
)
data class RuleApplication(
    @ColumnInfo(name = "rule_id")
    val ruleId: Long,

    // Snapshot so the audit list still reads well after the rule is renamed/deleted.
    @ColumnInfo(name = "rule_name")
    val ruleName: String,

    @ColumnInfo(name = "transaction_uid")
    val transactionUid: Int? = null,

    @ColumnInfo(name = "transaction_signature")
    val transactionSignature: String,

    // [{"field":"category","before":null,"after":"FOOD"}]
    @ColumnInfo(name = "fields_modified_json")
    val fieldsModifiedJson: String,

    @ColumnInfo(name = "blocked", defaultValue = "0")
    val blocked: Boolean = false,

    @ColumnInfo(name = "applied_at")
    val appliedAt: Date = Date(),
) {
    @PrimaryKey(autoGenerate = true) var id: Long = 0
}
