package com.danilkinkin.buckwheat.billbreakdown.data

import androidx.room.withTransaction
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillDraft
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillItemDraft
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.DatabaseModule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.io.File
import java.math.BigDecimal
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

// Owns bill_details/bill_items rows and their receipt files. The parent Transaction is
// only ever READ here: bill items never change the expense amount.
data class BillWithItems(val detail: BillDetail, val items: List<BillItem>)

@Singleton
class BillRepository @Inject constructor(
    private val db: DatabaseModule,
    private val billDetailDao: BillDetailDao,
    private val billItemDao: BillItemDao,
    private val transactionDao: TransactionDao,
    private val imageStore: BillImageStore,
) {
    fun billFor(uid: Int): Flow<BillWithItems?> = combine(
        billDetailDao.getByParent(uid),
        billItemDao.itemsForParent(uid),
    ) { detail, items -> detail?.let { BillWithItems(it, items) } }

    suspend fun parent(uid: Int) = transactionDao.getById(uid)

    suspend fun saveDraft(
        transactionUid: Int,
        draft: BillDraft,
        stagedImage: File?,
        verified: Boolean,
        ocrStatus: BillOcrStatus = BillOcrStatus.MANUAL,
    ): Result<Long> {
        val parent = transactionDao.getById(transactionUid)
            ?: return Result.failure(IllegalArgumentException("Parent transaction $transactionUid missing"))
        if (parent.type != TransactionType.SPENT) {
            return Result.failure(IllegalArgumentException("Bills attach only to spends"))
        }
        validateDraft(draft)?.let { return Result.failure(it) }
        if (billDetailDao.getByParentNow(transactionUid) != null) {
            return Result.failure(IllegalStateException("A bill is already attached"))
        }

        val persistedPath = if (stagedImage != null) {
            imageStore.persist(stagedImage)
                ?: return Result.failure(java.io.IOException("Could not persist receipt image"))
        } else {
            null
        }

        return try {
            val now = Date()
            val billId = db.withTransaction {
                val detailId = billDetailDao.insert(
                    BillDetail(
                        parentTransactionId = transactionUid,
                        merchantName = draft.merchantName,
                        billDate = draft.billDate,
                        receiptImagePath = persistedPath,
                        ocrStatus = ocrStatus.name,
                        verificationStatus = if (verified) {
                            BillVerificationStatus.VERIFIED.name
                        } else {
                            BillVerificationStatus.UNVERIFIED.name
                        },
                        subtotal = draft.subtotal,
                        taxTotal = draft.taxTotal,
                        discountTotal = draft.discountTotal,
                        extractedTotal = draft.extractedTotal,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                billItemDao.insertAll(draft.items.mapIndexed { index, item -> item.toEntity(detailId, index) })
                detailId
            }
            stagedImage?.let { imageStore.deleteStaged(it) }
            Result.success(billId)
        } catch (t: Throwable) {
            persistedPath?.let { imageStore.delete(it) }
            Result.failure(t)
        }
    }

    suspend fun replaceDraft(billId: Long, draft: BillDraft, verified: Boolean): Result<Unit> {
        validateDraft(draft)?.let { return Result.failure(it) }
        val detail = billDetailDao.getById(billId)
            ?: return Result.failure(IllegalArgumentException("Bill $billId missing"))
        return try {
            val now = Date()
            db.withTransaction {
                billItemDao.deleteForBill(billId)
                billItemDao.insertAll(draft.items.mapIndexed { index, item -> item.toEntity(billId, index) })
                billDetailDao.update(
                    detail.copy(
                        merchantName = draft.merchantName,
                        billDate = draft.billDate,
                        subtotal = draft.subtotal,
                        taxTotal = draft.taxTotal,
                        discountTotal = draft.discountTotal,
                        extractedTotal = draft.extractedTotal,
                        verificationStatus = if (verified) {
                            BillVerificationStatus.VERIFIED.name
                        } else {
                            BillVerificationStatus.NEEDS_REVIEW.name
                        },
                        updatedAt = now,
                    ),
                )
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun addItem(billId: Long, draft: BillItemDraft): Result<Long> = runCatching {
        require(draft.itemName.isNotBlank()) { "Item name is blank" }
        require(draft.lineTotal >= BigDecimal.ZERO) { "Negative line total" }
        require(draft.quantity > BigDecimal.ZERO) { "Quantity must be positive" }
        db.withTransaction {
            val position = (billItemDao.itemsForNow(billId).maxOfOrNull { it.position } ?: -1) + 1
            markNeedsReview(billId)
            billItemDao.insert(draft.toEntity(billId, position))
        }
    }

    suspend fun updateItem(itemId: Long, draft: BillItemDraft): Result<Unit> = runCatching {
        require(draft.itemName.isNotBlank()) { "Item name is blank" }
        require(draft.lineTotal >= BigDecimal.ZERO) { "Negative line total" }
        val current = billItemDao.getById(itemId) ?: error("Item $itemId missing")
        db.withTransaction {
            markNeedsReview(current.billDetailId)
            billItemDao.update(
                current.copy(
                    itemName = draft.itemName,
                    category = draft.suggestedCategory,
                    quantity = draft.quantity,
                    unitPrice = draft.unitPrice,
                    lineTotal = draft.lineTotal,
                    isEdited = true,
                ),
            )
        }
    }

    suspend fun deleteItem(itemId: Long): Result<Unit> = runCatching {
        val current = billItemDao.getById(itemId) ?: error("Item $itemId missing")
        db.withTransaction {
            markNeedsReview(current.billDetailId)
            billItemDao.deleteById(itemId)
        }
    }

    suspend fun setCategory(itemId: Long, category: String?): Result<Unit> = runCatching {
        billItemDao.setCategory(itemId, category)
    }

    suspend fun markVerified(billId: Long): Result<Unit> = runCatching {
        val detail = billDetailDao.getById(billId) ?: error("Bill $billId missing")
        billDetailDao.update(
            detail.copy(
                verificationStatus = BillVerificationStatus.VERIFIED.name,
                updatedAt = Date(),
            ),
        )
    }

    suspend fun deleteBill(billId: Long): Result<Unit> = runCatching {
        val detail = billDetailDao.getById(billId) ?: return@runCatching
        db.withTransaction { billDetailDao.deleteById(billId) }
        detail.receiptImagePath?.let { imageStore.delete(it) }
    }

    // Deletes bills whose parent expense no longer exists (e.g. after a failed repair).
    suspend fun pruneOrphanBills() {
        billDetailDao.getAll().forEach { detail ->
            if (transactionDao.getById(detail.parentTransactionId) == null) {
                deleteBill(detail.id)
            }
        }
    }

    suspend fun pruneOrphanReceipts() {
        imageStore.pruneOrphans(billDetailDao.allReceiptPaths().toSet())
    }

    fun search(
        filters: BillSearchFilters,
        limit: Int = SEARCH_LIMIT,
        offset: Int = 0,
    ): Flow<List<BillItemRow>> {
        // A picked date is a whole day: expand both bounds so the To day is inclusive.
        val (start, end) = normalizeDayRange(filters.start, filters.end)
        return billItemDao.search(
            query = escapeLike(filters.query.trim()),
            merchant = filters.merchant.trim(),
            start = start?.startOfDay(),
            endExclusive = end?.startOfNextDay(),
            filterCategories = if (filters.categories.isEmpty()) 0 else 1,
            categories = filters.categories,
            verifiedOnly = if (filters.verifiedOnly) 1 else 0,
            limit = limit,
            offset = offset,
        )
    }

    fun merchants(): Flow<List<String>> = billItemDao.merchants()

    fun usedCategories(): Flow<List<String>> = billItemDao.usedCategories()

    fun analytics(range: DateRange): Flow<List<BillItemRow>> {
        val (start, end) = normalizeDayRange(range.start, range.end)
        return billItemDao.analyticsRows(start?.startOfDay(), end?.startOfNextDay())
    }

    private suspend fun markNeedsReview(billId: Long) {
        val detail = billDetailDao.getById(billId) ?: return
        if (detail.verificationStatus == BillVerificationStatus.VERIFIED.name) {
            billDetailDao.update(
                detail.copy(
                    verificationStatus = BillVerificationStatus.NEEDS_REVIEW.name,
                    updatedAt = Date(),
                ),
            )
        } else {
            billDetailDao.update(detail.copy(updatedAt = Date()))
        }
    }

    private fun validateDraft(draft: BillDraft): Exception? {
        draft.items.firstOrNull {
            it.itemName.isBlank() || it.lineTotal < BigDecimal.ZERO ||
                it.quantity <= BigDecimal.ZERO || it.unitPrice < BigDecimal.ZERO
        }?.let { return IllegalArgumentException("Invalid item: ${it.tempId}") }
        return null
    }

    private fun BillItemDraft.toEntity(billId: Long, position: Int) = BillItem(
        billDetailId = billId,
        itemName = itemName.trim(),
        category = suggestedCategory,
        quantity = quantity,
        unitPrice = unitPrice,
        lineTotal = lineTotal,
        confidenceScore = confidenceScore,
        position = position,
    )

    private companion object {
        const val SEARCH_LIMIT = 500
    }
}
