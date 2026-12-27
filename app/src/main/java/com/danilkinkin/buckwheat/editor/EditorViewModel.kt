package com.danilkinkin.buckwheat.editor

import androidx.lifecycle.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.danilkinkin.buckwheat.billbreakdown.data.PendingBillDraftStore
import com.danilkinkin.buckwheat.data.entities.Transaction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.danilkinkin.buckwheat.util.join
import com.danilkinkin.buckwheat.util.tryConvertStringToNumber
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Date
import javax.inject.Inject

enum class EditMode { ADD, EDIT }
enum class EditStage { IDLE, CREATING_SPENT, EDIT_SPENT, COMMITTING_SPENT }

@HiltViewModel
class EditorViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val pendingBillDraftStore: PendingBillDraftStore,
) : ViewModel() {
    var mode = MutableStateFlow(EditMode.ADD)
    var stage = MutableStateFlow(EditStage.IDLE)

    var editedTransaction: Transaction? = null
    var currentDate: Date by mutableStateOf(Date())
    var currentSpent: BigDecimal = BigDecimal.ZERO
    var currentComment = MutableStateFlow("")
    var rawSpentValue = MutableStateFlow("")
    var currentCategory = MutableStateFlow<String?>(null)
    // Editor category sheet toggle: when on (default), picking a category also
    // remembers the merchant as a locked USER rule and backfills unlocked siblings.
    var rememberMerchant = MutableStateFlow(true)
    // Selected account for the spend being edited/created. Null means "no explicit
    // choice" and resolves to the default account (see AccountBalances); the editor
    // selector displays the default account in that case.
    var currentAccountId = MutableStateFlow<Long?>(null)
    val currentPaymentMethod = MutableStateFlow<String?>(null)

    fun startEditingSpent(transaction: Transaction) {
        pendingBillDraftStore.clear()
        editedTransaction = transaction
        currentSpent = transaction.value
        currentDate = transaction.date
        currentComment.value = transaction.comment
        rawSpentValue.value = tryConvertStringToNumber(transaction.value.toString()).join(third = false)
        currentCategory.value = transaction.category
        currentAccountId.value = transaction.accountId
        currentPaymentMethod.value = transaction.paymentMethod
        rememberMerchant.value = true

        stage.value = EditStage.EDIT_SPENT
        mode.value = EditMode.EDIT
    }

    fun selectWidgetPayment(id: Long, method: String) {
        if (stage.value != EditStage.IDLE || pendingBillDraftStore.peek() != null ||
            editedTransaction != null || currentComment.value.isNotBlank() ||
            currentCategory.value != null || rawSpentValue.value.isNotBlank()
        ) return
        currentAccountId.value = id
        currentPaymentMethod.value = method
    }

    // Reuse only the editable fields. No source UID, receipt, rule or original date.
    fun repeatExpense(transaction: Transaction): Boolean {
        if (stage.value != EditStage.IDLE || pendingBillDraftStore.peek() != null ||
            currentComment.value.isNotBlank() || currentCategory.value != null ||
            transaction.type != com.danilkinkin.buckwheat.data.entities.TransactionType.SPENT ||
            transaction.isBudgetMarker || transaction.isDeleted || transaction.value.signum() <= 0
        ) return false
        mode.value = EditMode.ADD
        editedTransaction = null
        currentDate = Date()
        currentComment.value = transaction.comment
        currentCategory.value = transaction.category
        currentAccountId.value = transaction.accountId
        currentPaymentMethod.value = transaction.paymentMethod
        rememberMerchant.value = false
        rawSpentValue.value = transaction.value.stripTrailingZeros().toPlainString()
        modifyEditingSpent(transaction.value)
        return true
    }

    fun startCreatingSpent() {
        pendingBillDraftStore.clear()
        currentSpent = BigDecimal.ZERO
        currentCategory.value = null
        // The account and card can be chosen before entering the first digit.
        rememberMerchant.value = true

        stage.value = EditStage.CREATING_SPENT
    }

    fun modifyEditingSpent(value: BigDecimal) {
        currentSpent = value

        stage.value = EditStage.EDIT_SPENT
    }

    fun resetEditingSpent() {
        pendingBillDraftStore.clear()
        currentSpent = BigDecimal.ZERO
        currentDate = Date()
        currentComment.value = ""
        rawSpentValue.value = ""
        currentCategory.value = null
        currentAccountId.value = null
        currentPaymentMethod.value = null
        rememberMerchant.value = true

        stage.value = EditStage.IDLE
        mode.value = EditMode.ADD
        editedTransaction = null
    }

    fun canCommitEditingSpent(): Boolean {
        if (stage.value !== EditStage.EDIT_SPENT) return false

        val formatSpent = currentSpent
            .setScale(2, RoundingMode.HALF_EVEN)
            .stripTrailingZeros()
            .toPlainString()

        return formatSpent != "0"
    }

    /**
     * Marks a save as in flight. Set synchronously from the apply key so a second tap
     * fails [canCommitEditingSpent] instead of inserting the same spend twice.
     */
    fun commitStarted() {
        stage.value = EditStage.COMMITTING_SPENT
    }

    /** Re-enables the apply key after a blocked or failed save. */
    fun commitFinished() {
        if (stage.value == EditStage.COMMITTING_SPENT) {
            stage.value = if (mode.value == EditMode.EDIT) EditStage.EDIT_SPENT else EditStage.CREATING_SPENT
        }
    }
}
