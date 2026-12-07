package com.danilkinkin.buckwheat.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.danilkinkin.buckwheat.data.entities.PendingCapture
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingCaptureDao {
    @Query("SELECT * FROM pending_captures ORDER BY detected_at DESC")
    fun getAll(): Flow<List<PendingCapture>>

    @Query("SELECT COUNT(*) FROM pending_captures")
    fun getCount(): Flow<Int>

    /** @return row id, or -1 when the dedup key already exists (same alert re-posted). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(capture: PendingCapture): Long

    @Query("DELETE FROM pending_captures WHERE id = :id")
    suspend fun deleteById(id: Int)

    @Query("DELETE FROM pending_captures WHERE detected_at < :beforeEpochMillis")
    suspend fun deleteDetectedBefore(beforeEpochMillis: Long)
}
