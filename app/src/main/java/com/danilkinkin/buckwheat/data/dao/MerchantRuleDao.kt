package com.danilkinkin.buckwheat.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.danilkinkin.buckwheat.data.entities.MerchantRule
import kotlinx.coroutines.flow.Flow

@Dao
interface MerchantRuleDao {
    @Query("SELECT * FROM merchant_rules ORDER BY updated_at DESC, id DESC")
    fun getAll(): Flow<List<MerchantRule>>

    @Query("SELECT * FROM merchant_rules ORDER BY updated_at DESC, id DESC")
    suspend fun getAllNow(): List<MerchantRule>

    @Query("SELECT * FROM merchant_rules WHERE pattern = :pattern")
    suspend fun getByPattern(pattern: String): MerchantRule?

    @Query("SELECT * FROM merchant_rules WHERE category = :category")
    suspend fun getByCategory(category: String): List<MerchantRule>

    @Query("SELECT COUNT(*) FROM merchant_rules WHERE category = :category")
    suspend fun countByCategory(category: String): Int

    // pattern is unique: replace keeps one row per merchant and re-stamps the id.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: MerchantRule): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rules: List<MerchantRule>)

    @Query("DELETE FROM merchant_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM merchant_rules WHERE category = :category")
    suspend fun deleteByCategory(category: String)

    @Query("UPDATE merchant_rules SET category = :newCategory, updated_at = :updatedAt WHERE category = :oldCategory")
    suspend fun renameCategory(oldCategory: String, newCategory: String, updatedAt: Long): Int

    @Query("DELETE FROM merchant_rules")
    suspend fun deleteAll()
}
