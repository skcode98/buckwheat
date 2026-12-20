package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// Provenance of a merchant -> category rule. Only USER rules may be locked: AI and
// import heuristics can suggest a category but never own the merchant.
enum class MerchantRuleSource {
    USER,
    AI,
    AUTO,
    IMPORT,
    ;

    companion object {
        fun fromStored(value: String?): MerchantRuleSource =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: USER
    }
}

// Learned merchant mapping (F10): normalized merchant -> category. `pattern` is
// MerchantCategoryMemory.normalizeMerchant(comment), so every write path must normalize
// first. Rows are unique per pattern; a user correction replaces the row and locks it,
// after which AI/keyword assignment can no longer overwrite the merchant.
@Entity(
    tableName = "merchant_rules",
    indices = [Index(value = ["pattern"], unique = true)],
)
data class MerchantRule(
    @ColumnInfo(name = "pattern")
    val pattern: String,

    // SpendCategory.name or a custom category name (the string stored on transactions).
    @ColumnInfo(name = "category")
    val category: String,

    // True only when the user set the category explicitly. AI/import rules stay unlocked.
    @ColumnInfo(name = "locked_by_user", defaultValue = "0")
    val lockedByUser: Boolean = false,

    @ColumnInfo(name = "source", defaultValue = "USER")
    val source: String = MerchantRuleSource.USER.name,

    @ColumnInfo(name = "hit_count", defaultValue = "0")
    val hitCount: Int = 0,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
) {
    @PrimaryKey(autoGenerate = true) var id: Long = 0

    val sourceType: MerchantRuleSource get() = MerchantRuleSource.fromStored(source)
}
