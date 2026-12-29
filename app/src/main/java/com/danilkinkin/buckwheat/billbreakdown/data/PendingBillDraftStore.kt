package com.danilkinkin.buckwheat.billbreakdown.data

import com.danilkinkin.buckwheat.billbreakdown.ocr.BillDraft
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

// Draft bill waiting for the expense it was created for to get its row id.
// In-memory only: process death drops it and the user re-scans (documented).
data class PendingBillDraft(
    val draft: BillDraft,
    val stagedImage: File?,
    val verified: Boolean,
    // Set when the spend was inserted but attaching this draft failed; a retry
    // re-attempts only the attachment instead of inserting a duplicate spend.
    val savedTransactionUid: Int? = null,
)

@Singleton
class PendingBillDraftStore @Inject constructor() {
    private var pending: PendingBillDraft? = null

    @Synchronized
    fun set(value: PendingBillDraft) {
        pending = value
    }

    @Synchronized
    fun peek(): PendingBillDraft? = pending

    @Synchronized
    fun clear() {
        pending = null
    }
}
