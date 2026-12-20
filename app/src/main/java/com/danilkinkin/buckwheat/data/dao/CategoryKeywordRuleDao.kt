package com.danilkinkin.buckwheat.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.danilkinkin.buckwheat.data.entities.CategoryKeywordRule
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryKeywordRuleDao {
    @Query("SELECT * FROM category_keyword_rules ORDER BY category ASC, position ASC, id ASC")
    fun getAll(): Flow<List<CategoryKeywordRule>>

    @Query("SELECT * FROM category_keyword_rules ORDER BY category ASC, position ASC, id ASC")
    suspend fun getAllNow(): List<CategoryKeywordRule>

    @Query("SELECT * FROM category_keyword_rules WHERE category = :category ORDER BY position ASC, id ASC")
    suspend fun getForCategory(category: String): List<CategoryKeywordRule>

    @Insert
    suspend fun insert(rule: CategoryKeywordRule): Long

    @Insert
    suspend fun insertAll(rules: List<CategoryKeywordRule>)

    @Query("DELETE FROM category_keyword_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM category_keyword_rules WHERE category = :category")
    suspend fun deleteByCategory(category: String)

    @Query("UPDATE category_keyword_rules SET position = :position WHERE id = :id")
    suspend fun updatePosition(id: Long, position: Int)

    @Query("UPDATE category_keyword_rules SET kind = :kind WHERE id = :id")
    suspend fun updateKind(id: Long, kind: String)

    @Query("UPDATE category_keyword_rules SET category = :newCategory WHERE category = :oldCategory")
    suspend fun renameCategory(oldCategory: String, newCategory: String): Int

    @Query("DELETE FROM category_keyword_rules")
    suspend fun deleteAll()
}
