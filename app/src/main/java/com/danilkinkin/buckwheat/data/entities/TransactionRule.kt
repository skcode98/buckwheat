package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Date

/**
 * One user-defined automation rule (F9). Conditions and actions are stored as
 * org.json arrays in TEXT, so the schema stays stable as the typed model grows:
 *
 *   conditions_json: [{"field":"AMOUNT","operator":"GREATER_THAN","value":"500"}]
 *   actions_json:    [{"type":"SET_CATEGORY","value":"FOOD"}]
 *
 * Decoding is defensive (unknown fields/operators are skipped), so a rule
 * written by a newer build never crashes an older one. [isTemplate] marks rows
 * created from a preset; it does not affect evaluation - [isActive] does.
 */
@Entity(
    tableName = "rules",
    indices = [Index(value = ["priority", "is_active"])],
)
data class TransactionRule(
    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "description", defaultValue = "")
    val description: String = "",

    // Lower runs first; ties are broken by id.
    @ColumnInfo(name = "priority", defaultValue = "100")
    val priority: Int = 100,

    @ColumnInfo(name = "is_active", defaultValue = "1")
    val isActive: Boolean = true,

    @ColumnInfo(name = "is_template", defaultValue = "0")
    val isTemplate: Boolean = false,

    @ColumnInfo(name = "conditions_json")
    val conditionsJson: String,

    @ColumnInfo(name = "actions_json")
    val actionsJson: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Date = Date(),

    @ColumnInfo(name = "updated_at")
    val updatedAt: Date = Date(),
) {
    @PrimaryKey(autoGenerate = true) var id: Long = 0
}
