package com.danilkinkin.buckwheat.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.danilkinkin.buckwheat.data.entities.CaptureStatus
import com.danilkinkin.buckwheat.data.entities.PendingCapture
import com.danilkinkin.buckwheat.data.entities.TransactionType
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal
import java.util.Date

@Dao
interface PendingCaptureDao {
    @Query("SELECT * FROM pending_captures ORDER BY detected_at DESC")
    fun getAll(): Flow<List<PendingCapture>>

    @Query("SELECT COUNT(*) FROM pending_captures")
    fun getCount(): Flow<Int>

    /** @return row id, or -1 when the dedup key already exists (same alert re-posted). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(capture: PendingCapture): Long

    @Query(
        "SELECT COUNT(*) FROM pending_captures " +
            "WHERE package_name = :packageName " +
            "AND type = :type AND amount = :amount " +
            "AND LOWER(merchant) = :merchantLower " +
            "AND detected_at BETWEEN :fromEpochMillis AND :toEpochMillis"
    )
    suspend fun countRecentSameAmountMerchant(
        packageName: String,
        type: com.danilkinkin.buckwheat.data.entities.TransactionType,
        amount: java.math.BigDecimal,
        merchantLower: String,
        fromEpochMillis: Long,
        toEpochMillis: Long,
    ): Int

    @Query("DELETE FROM pending_captures WHERE id = :id")
    suspend fun deleteById(id: Int)

    @Query("DELETE FROM pending_captures WHERE detected_at < :beforeEpochMillis")
    suspend fun deleteDetectedBefore(beforeEpochMillis: Long)

    // --- lifecycle lookups (F2/F3) ---

    @Query("DELETE FROM pending_captures")
    suspend fun deleteAll()

    @Query("SELECT * FROM pending_captures WHERE id = :id")
    suspend fun getById(id: Int): PendingCapture?

    /**
     * Duplicate-key probe: returns the row in ANY status, so the caller can distinguish
     * "re-post of a live row" from "re-post of a tombstone" (bump [PendingCapture.repostCount])
     * and "new".
     */
    @Query("SELECT * FROM pending_captures WHERE dedup_key = :dedupKey LIMIT 1")
    suspend fun findByDedupKey(dedupKey: String): PendingCapture?

    /** Open captures near a timestamp, for reference-window / fuzzy candidate preparation. */
    @Query(
        "SELECT * FROM pending_captures " +
            "WHERE detected_at BETWEEN :fromEpochMillis AND :toEpochMillis " +
            "AND status IN ('PENDING', 'NEEDS_REVIEW', 'READY') " +
            "ORDER BY detected_at ASC"
    )
    suspend fun getOpenInWindow(fromEpochMillis: Long, toEpochMillis: Long): List<PendingCapture>

    /** F2 UPI window: the live row with the same reference/type/amount inside the window. */
    @Query(
        "SELECT * FROM pending_captures " +
            "WHERE reference = :reference AND type = :type AND amount = :amount " +
            "AND detected_at BETWEEN :fromEpochMillis AND :toEpochMillis " +
            "AND status IN ('PENDING', 'NEEDS_REVIEW', 'READY') " +
            "ORDER BY detected_at ASC LIMIT 1"
    )
    suspend fun findRecentByReference(
        reference: String,
        type: TransactionType,
        amount: BigDecimal,
        fromEpochMillis: Long,
        toEpochMillis: Long,
    ): PendingCapture?

    // --- lists/counts: open-only for the badge, status-filtered for the capture log ---

    @Query(
        "SELECT * FROM pending_captures " +
            "WHERE status IN ('PENDING', 'NEEDS_REVIEW', 'READY') ORDER BY detected_at DESC"
    )
    fun getAllOpen(): Flow<List<PendingCapture>>

    @Query("SELECT COUNT(*) FROM pending_captures WHERE status IN ('PENDING', 'NEEDS_REVIEW', 'READY')")
    fun getOpenCount(): Flow<Int>

    @Query("SELECT * FROM pending_captures WHERE status = :status ORDER BY detected_at DESC")
    fun getByStatus(status: CaptureStatus): Flow<List<PendingCapture>>

    @Query("SELECT COUNT(*) FROM pending_captures WHERE status = :status")
    fun getCountByStatus(status: CaptureStatus): Flow<Int>

    // --- transitions (tombstone on resolution, never hard-delete) ---

    @Query("UPDATE pending_captures SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Int, status: CaptureStatus): Int

    @Query("UPDATE pending_captures SET status = :status, resolved_at = :resolvedAt WHERE id = :id")
    suspend fun resolve(id: Int, status: CaptureStatus, resolvedAt: Date): Int

    @Query(
        "UPDATE pending_captures SET status = 'CONFIRMED', " +
            "linked_transaction_id = :transactionId, resolved_at = :resolvedAt WHERE id = :id"
    )
    suspend fun markConfirmed(id: Int, transactionId: Int, resolvedAt: Date): Int

    @Query("UPDATE pending_captures SET status = 'DISMISSED', resolved_at = :resolvedAt WHERE id = :id")
    suspend fun markDismissed(id: Int, resolvedAt: Date): Int

    @Query(
        "UPDATE pending_captures SET status = 'DUPLICATE', linked_transaction_id = :transactionId, " +
            "merge_score = :mergeScore, resolved_at = :resolvedAt WHERE id = :id"
    )
    suspend fun markDuplicate(id: Int, transactionId: Int?, mergeScore: Double?, resolvedAt: Date): Int

    @Query(
        "UPDATE pending_captures SET status = 'MERGED', linked_transaction_id = :transactionId, " +
            "merge_score = :mergeScore, resolved_at = :resolvedAt WHERE id = :id"
    )
    suspend fun markMerged(id: Int, transactionId: Int, mergeScore: Double?, resolvedAt: Date): Int

    @Query("UPDATE pending_captures SET merge_score = :mergeScore WHERE id = :id")
    suspend fun updateMergeScore(id: Int, mergeScore: Double?): Int

    /** F2 tombstone path: a re-post of an already-known alert bumps this counter. */
    @Query("UPDATE pending_captures SET repost_count = repost_count + 1 WHERE id = :id")
    suspend fun incrementRepostCount(id: Int): Int

    /**
     * F2 "keep the better copy": the caller passes the winning values (existing or
     * incoming); nullable fields fall back to what the row already has.
     */
    @Query(
        "UPDATE pending_captures SET " +
            "merchant = :merchant, " +
            "account_id = COALESCE(:accountId, account_id), " +
            "currency_code = COALESCE(:currencyCode, currency_code), " +
            "reference = COALESCE(:reference, reference) " +
            "WHERE id = :id"
    )
    suspend fun enrich(
        id: Int,
        merchant: String,
        accountId: Long?,
        currencyCode: String?,
        reference: String?,
    ): Int

    // --- retention ---

    /** Prune terminal rows after the retention window; open rows stay until resolved. */
    @Query(
        "DELETE FROM pending_captures WHERE " +
            "status IN ('CONFIRMED', 'MERGED', 'DISMISSED', 'DUPLICATE', 'FAILED') " +
            "AND detected_at < :beforeEpochMillis"
    )
    suspend fun deleteResolvedBefore(beforeEpochMillis: Long): Int

    /** Shorter retention for one status (e.g. FAILED noise). */
    @Query("DELETE FROM pending_captures WHERE status = :status AND detected_at < :beforeEpochMillis")
    suspend fun deleteByStatusBefore(status: CaptureStatus, beforeEpochMillis: Long): Int
}
