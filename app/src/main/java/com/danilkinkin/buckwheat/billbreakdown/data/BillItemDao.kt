package com.danilkinkin.buckwheat.billbreakdown.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.util.Date

// Search/analytics row: the item plus the parent bill fields the UI shows.
data class BillItemRow(
    @Embedded val item: BillItem,
    @ColumnInfo(name = "merchant_name") val merchantName: String?,
    @ColumnInfo(name = "bill_date") val billDate: Date,
    @ColumnInfo(name = "parent_transaction_id") val parentTransactionId: Int,
    @ColumnInfo(name = "receipt_image_path") val receiptImagePath: String?,
    @ColumnInfo(name = "verification_status") val verificationStatus: String,
)

@Dao
interface BillItemDao {
    @Query("SELECT * FROM bill_items WHERE id = :id")
    suspend fun getById(id: Long): BillItem?

    @Insert
    suspend fun insert(item: BillItem): Long

    @Insert
    suspend fun insertAll(items: List<BillItem>): List<Long>

    @Update
    suspend fun update(item: BillItem)

    @Query("DELETE FROM bill_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM bill_items WHERE bill_detail_id = :billId")
    suspend fun deleteForBill(billId: Long)

    @Query("SELECT * FROM bill_items")
    suspend fun getAll(): List<BillItem>

    @Query("DELETE FROM bill_items")
    suspend fun deleteAll()

    @Query("UPDATE bill_items SET category = :category WHERE id = :itemId")
    suspend fun setCategory(itemId: Long, category: String?)

    @Query("UPDATE bill_items SET category = :newCategory WHERE category = :oldCategory")
    suspend fun renameCategory(oldCategory: String, newCategory: String): Int

    @Query("SELECT COUNT(*) FROM bill_items WHERE category = :category")
    suspend fun countByCategory(category: String): Int

    @Query("SELECT * FROM bill_items WHERE bill_detail_id = :billId ORDER BY position")
    fun itemsFor(billId: Long): Flow<List<BillItem>>

    @Query("SELECT * FROM bill_items WHERE bill_detail_id = :billId ORDER BY position")
    suspend fun itemsForNow(billId: Long): List<BillItem>

    @Query(
        """
        SELECT bi.* FROM bill_items bi
        INNER JOIN bill_details bd ON bd.id = bi.bill_detail_id
        WHERE bd.parent_transaction_id = :uid
        ORDER BY bi.position
        """,
    )
    fun itemsForParent(uid: Int): Flow<List<BillItem>>

    // Query strings arrive already escaped (BillSearchFilters.escapeLike). The merchant
    // filter is an exact match because the chip lists distinct stored merchant names.
    // `endExclusive` is the start of the day after the selected To date.
    @Query(
        """
        SELECT bi.*, bd.merchant_name, bd.bill_date, bd.parent_transaction_id,
               bd.receipt_image_path, bd.verification_status
        FROM bill_items bi
        INNER JOIN bill_details bd ON bd.id = bi.bill_detail_id
        WHERE (:query = '' OR bi.item_name LIKE '%' || :query || '%' ESCAPE '\')
          AND (:merchant = '' OR bd.merchant_name = :merchant)
          AND (:start IS NULL OR bd.bill_date >= :start)
          AND (:endExclusive IS NULL OR bd.bill_date < :endExclusive)
          AND (:filterCategories = 0 OR bi.category IN (:categories))
          AND (:verifiedOnly = 0 OR bd.verification_status = 'VERIFIED')
        ORDER BY bd.bill_date DESC, bi.position ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    fun search(
        query: String,
        merchant: String,
        start: Date?,
        endExclusive: Date?,
        filterCategories: Int,
        categories: List<String>,
        verifiedOnly: Int,
        limit: Int,
        offset: Int,
    ): Flow<List<BillItemRow>>

    @Query(
        """
        SELECT bi.*, bd.merchant_name, bd.bill_date, bd.parent_transaction_id,
               bd.receipt_image_path, bd.verification_status
        FROM bill_items bi
        INNER JOIN bill_details bd ON bd.id = bi.bill_detail_id
        WHERE (:start IS NULL OR bd.bill_date >= :start)
          AND (:endExclusive IS NULL OR bd.bill_date < :endExclusive)
        ORDER BY bd.bill_date DESC, bi.position ASC
        """,
    )
    fun analyticsRows(start: Date?, endExclusive: Date?): Flow<List<BillItemRow>>

    @Query("SELECT DISTINCT merchant_name FROM bill_details WHERE merchant_name IS NOT NULL AND merchant_name <> '' ORDER BY merchant_name")
    fun merchants(): Flow<List<String>>

    @Query("SELECT DISTINCT category FROM bill_items WHERE category IS NOT NULL AND category <> '' ORDER BY category")
    fun usedCategories(): Flow<List<String>>
}
