package com.danilkinkin.buckwheat.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.danilkinkin.buckwheat.data.entities.CaptureRejection
import kotlinx.coroutines.flow.Flow
import java.util.Date

@Dao
interface CaptureRejectionDao {
    @Insert
    suspend fun insert(rejection: CaptureRejection): Long

    @Query("SELECT * FROM capture_rejections ORDER BY detected_at DESC")
    fun getAll(): Flow<List<CaptureRejection>>

    @Query("SELECT * FROM capture_rejections WHERE resolved_at IS NULL ORDER BY detected_at DESC")
    fun getUnresolved(): Flow<List<CaptureRejection>>

    @Query("SELECT COUNT(*) FROM capture_rejections WHERE resolved_at IS NULL")
    fun getUnresolvedCount(): Flow<Int>

    @Query("UPDATE capture_rejections SET resolved_at = :resolvedAt WHERE id = :id")
    suspend fun markResolved(id: Long, resolvedAt: Date): Int

    @Query("DELETE FROM capture_rejections WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM capture_rejections WHERE detected_at < :beforeEpochMillis")
    suspend fun deleteDetectedBefore(beforeEpochMillis: Long): Int
}
