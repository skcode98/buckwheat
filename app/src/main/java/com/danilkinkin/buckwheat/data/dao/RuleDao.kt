package com.danilkinkin.buckwheat.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.danilkinkin.buckwheat.data.entities.RuleApplication
import com.danilkinkin.buckwheat.data.entities.TransactionRule
import kotlinx.coroutines.flow.Flow
import java.util.Date

@Dao
interface RuleDao {
    // ---- rules ----

    @Query("SELECT * FROM rules ORDER BY priority ASC, id ASC")
    fun getAll(): Flow<List<TransactionRule>>

    @Query("SELECT * FROM rules ORDER BY priority ASC, id ASC")
    suspend fun getAllNow(): List<TransactionRule>

    // The hot path: evaluated on every spend add/edit.
    @Query("SELECT * FROM rules WHERE is_active = 1 ORDER BY priority ASC, id ASC")
    suspend fun getActiveNow(): List<TransactionRule>

    @Query("SELECT * FROM rules WHERE id = :id")
    suspend fun getById(id: Long): TransactionRule?

    @Insert
    suspend fun insert(rule: TransactionRule): Long

    @Insert
    suspend fun insertAll(rules: List<TransactionRule>)

    @Update
    suspend fun update(rule: TransactionRule)

    @Query("UPDATE rules SET is_active = :active, updated_at = :updatedAt WHERE id = :id")
    suspend fun setActive(id: Long, active: Boolean, updatedAt: Date)

    @Query("DELETE FROM rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM rules")
    suspend fun deleteAll()

    // ---- audit ----

    @Insert
    suspend fun insertApplication(application: RuleApplication): Long

    @Insert
    suspend fun insertApplications(applications: List<RuleApplication>)

    @Query("SELECT * FROM rule_applications ORDER BY applied_at DESC, id DESC LIMIT :limit")
    fun getRecentApplications(limit: Int): Flow<List<RuleApplication>>

    @Query("SELECT * FROM rule_applications ORDER BY applied_at DESC, id DESC LIMIT :limit")
    suspend fun getRecentApplicationsNow(limit: Int): List<RuleApplication>

    @Query("DELETE FROM rule_applications WHERE id = :id")
    suspend fun deleteApplication(id: Long)

    // Keeps the audit bounded (called after every insert).
    @Query(
        "DELETE FROM rule_applications WHERE id NOT IN " +
            "(SELECT id FROM rule_applications ORDER BY applied_at DESC, id DESC LIMIT :keep)",
    )
    suspend fun pruneApplications(keep: Int)

    @Query("DELETE FROM rule_applications")
    suspend fun deleteAllApplications()
}
