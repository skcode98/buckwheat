package com.danilkinkin.buckwheat.data.dao

import androidx.room.Dao
import androidx.room.Query
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction

// Raw rename-all statements needed by the tag/category normalization page. Kept in a
// dedicated DAO because the entities live in tables owned by other DAOs (including the
// archived rows); this only adds update paths and never changes the schema.
@Dao
interface TagNormalizationDao {
    @Query("SELECT * FROM transactions")
    suspend fun transactionsIncludingDeleted(): List<Transaction>

    @Query("SELECT * FROM archived_transactions")
    suspend fun archivedTransactions(): List<ArchivedTransaction>

    @Query("UPDATE transactions SET comment = :comment WHERE uid = :uid")
    suspend fun updateTransactionComment(uid: Int, comment: String): Int

    @Query("UPDATE archived_transactions SET comment = :comment WHERE uid = :uid")
    suspend fun updateArchivedComment(uid: Int, comment: String): Int

    @Query("SELECT DISTINCT category FROM bill_items WHERE category IS NOT NULL")
    suspend fun billCategories(): List<String>

    @Query("UPDATE transactions SET category = :newName WHERE category = :oldName")
    suspend fun renameTransactionCategory(oldName: String, newName: String): Int

    @Query("UPDATE archived_transactions SET category = :newName WHERE category = :oldName")
    suspend fun renameArchivedCategory(oldName: String, newName: String): Int

    @Query("UPDATE recurring_templates SET category = :newName WHERE category = :oldName")
    suspend fun renameRecurringCategory(oldName: String, newName: String): Int
}
