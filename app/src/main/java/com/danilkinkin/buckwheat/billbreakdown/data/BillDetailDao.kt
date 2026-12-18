package com.danilkinkin.buckwheat.billbreakdown.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.util.Date

@Dao
interface BillDetailDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(detail: BillDetail): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(details: List<BillDetail>): List<Long>

    @Update
    suspend fun update(detail: BillDetail)

    @Query("SELECT * FROM bill_details WHERE parent_transaction_id = :uid LIMIT 1")
    suspend fun getByParentNow(uid: Int): BillDetail?

    @Query("SELECT * FROM bill_details WHERE parent_transaction_id = :uid LIMIT 1")
    fun getByParent(uid: Int): Flow<BillDetail?>

    @Query("SELECT * FROM bill_details WHERE id = :id")
    suspend fun getById(id: Long): BillDetail?

    // transactions.uid is regenerated on edit; the logical FK is repointed instead of
    // cascading the bill away.
    @Query("UPDATE bill_details SET parent_transaction_id = :newUid, updated_at = :now WHERE parent_transaction_id = :oldUid")
    suspend fun reparent(oldUid: Int, newUid: Int, now: Date)

    @Query("UPDATE bill_details SET parent_transaction_id = :newUid, updated_at = :now WHERE id = :billId")
    suspend fun reparentById(billId: Long, newUid: Int, now: Date)

    @Query("SELECT receipt_image_path FROM bill_details WHERE receipt_image_path IS NOT NULL")
    suspend fun allReceiptPaths(): List<String>

    @Query("DELETE FROM bill_details WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM bill_details WHERE parent_transaction_id IN (:uids)")
    suspend fun deleteByParentUids(uids: List<Int>)

    @Query("SELECT * FROM bill_details")
    suspend fun getAll(): List<BillDetail>

    @Query("DELETE FROM bill_details")
    suspend fun deleteAll()
}
