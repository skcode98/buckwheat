package com.danilkinkin.buckwheat.billbreakdown

import org.junit.Assert.assertEquals
import org.junit.Test

// Save must never be a silent no-op: every sheet state maps to an explicit
// action, and an existing bill stays editable even without its parent expense.
class BillSaveRouteTest {

    @Test
    fun firstBillCanAttachBeforeExpenseExists() {
        val state = pendingBillState(null)
        assertEquals(BillStage.IDLE, state.stage)
        assertEquals(BillSaveRoute.ATTACH_PENDING, billSaveRoute(true, state.pendingMode, false, false))
    }

    @Test
    fun missingDraftRoutesToError() {
        assertEquals(
            BillSaveRoute.MISSING_DRAFT,
            billSaveRoute(hasDraft = false, pendingMode = false, hasExistingBill = false, hasParent = true),
        )
    }

    @Test
    fun pendingModeAttachesInsteadOfSaving() {
        assertEquals(
            BillSaveRoute.ATTACH_PENDING,
            billSaveRoute(hasDraft = true, pendingMode = true, hasExistingBill = false, hasParent = false),
        )
    }

    @Test
    fun existingBillCanBeReplacedWithoutParent() {
        assertEquals(
            BillSaveRoute.REPLACE_EXISTING,
            billSaveRoute(hasDraft = true, pendingMode = false, hasExistingBill = true, hasParent = false),
        )
    }

    @Test
    fun newBillSavesWhenParentExists() {
        assertEquals(
            BillSaveRoute.SAVE_NEW,
            billSaveRoute(hasDraft = true, pendingMode = false, hasExistingBill = false, hasParent = true),
        )
    }

    @Test
    fun newBillWithoutParentShowsAnError() {
        assertEquals(
            BillSaveRoute.MISSING_PARENT,
            billSaveRoute(hasDraft = true, pendingMode = false, hasExistingBill = false, hasParent = false),
        )
    }

    @Test
    fun pendingSaveKeepsTheStagedImageForTheExpense() {
        assertEquals(false, discardDeletesStagedImage(BillStage.PENDING_SAVE))
        assertEquals(true, discardDeletesStagedImage(BillStage.REVIEW))
    }
}
