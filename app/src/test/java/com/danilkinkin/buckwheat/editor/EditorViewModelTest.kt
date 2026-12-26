package com.danilkinkin.buckwheat.editor

import androidx.lifecycle.SavedStateHandle
import com.danilkinkin.buckwheat.billbreakdown.data.PendingBillDraftStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EditorViewModelTest {
    @Test
    fun firstDigitKeepsSelectedCardButResetClearsIt() {
        val editor = EditorViewModel(SavedStateHandle(), PendingBillDraftStore())
        editor.currentAccountId.value = 42L
        editor.currentPaymentMethod.value = "DEBIT:Blue"
        editor.startCreatingSpent()
        assertEquals(42L, editor.currentAccountId.value)
        assertEquals("DEBIT:Blue", editor.currentPaymentMethod.value)
        editor.resetEditingSpent()
        assertNull(editor.currentAccountId.value)
        assertNull(editor.currentPaymentMethod.value)
    }
}
