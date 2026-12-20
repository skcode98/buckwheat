package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "saved_categories",
    indices = [Index(value = ["name"], unique = true)],
)
data class SavedCategory(
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "emoji", defaultValue = "")
    val emoji: String = "",
    // Built-in SpendCategory this saved category was derived from (empty for user-only
    // categories). Renaming only changes `name`; the seed keyword list keeps resolving
    // to this category through seedName.
    @ColumnInfo(name = "seed_name", defaultValue = "")
    val seedName: String = "",
) {
    @PrimaryKey(autoGenerate = true) var id: Int = 0
}
