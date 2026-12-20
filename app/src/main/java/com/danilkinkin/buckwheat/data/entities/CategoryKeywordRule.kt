package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// INCLUDE adds a word-boundary keyword to a category, EXCLUDE vetoes the category when
// any of its keywords appears. A category matches only with at least one INCLUDE hit
// and no EXCLUDE hit.
enum class CategoryKeywordKind {
    INCLUDE,
    EXCLUDE,
    ;

    companion object {
        fun fromStored(value: String?): CategoryKeywordKind =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) }
                ?: INCLUDE
    }
}

// Ordered keyword rules for the offline classifier (F10). Rules are grouped by category
// and ordered by `position`: the first matching group wins. Keywords are stored
// lowercase; matching is case-insensitive with whole-word boundaries.
@Entity(
    tableName = "category_keyword_rules",
    indices = [Index(value = ["category", "position"])],
)
data class CategoryKeywordRule(
    @ColumnInfo(name = "category")
    val category: String,

    @ColumnInfo(name = "keyword")
    val keyword: String,

    @ColumnInfo(name = "kind", defaultValue = "INCLUDE")
    val kind: String = CategoryKeywordKind.INCLUDE.name,

    @ColumnInfo(name = "position", defaultValue = "0")
    val position: Int = 0,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,
) {
    @PrimaryKey(autoGenerate = true) var id: Long = 0

    val kindType: CategoryKeywordKind get() = CategoryKeywordKind.fromStored(kind)
}
