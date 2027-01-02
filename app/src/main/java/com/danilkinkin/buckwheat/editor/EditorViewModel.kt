package com.danilkinkin.buckwheat.editor

import androidx.lifecycle.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.danilkinkin.buckwheat.billbreakdown.data.PendingBillDraftStore
import com.danilkinkin.buckwheat.data.entities.MoodKind
import com.danilkinkin.buckwheat.data.entities.MoodSource
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionStatus
import com.danilkinkin.buckwheat.data.entities.SpendText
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
    var currentSpent by mutableStateOf(BigDecimal.ZERO)
    var currentComment = MutableStateFlow("")
    var currentNote by mutableStateOf("")
        private set
    private var literalTag: String? = null

    fun spendText(split: Boolean): SpendText {
        val tag = currentComment.value
        val note = currentNote.takeIf { it.isNotEmpty() || tag == literalTag }
        return SpendText.parse(tag, note, split)
    }

    fun setSpendText(text: SpendText) {
        currentComment.value = text.tag
        currentNote = text.note
        literalTag = text.tag
    }
    var rawSpentValue = MutableStateFlow("")
    // Shared calculator state so the keypad edits it while the main editor renders
    // the live expression and result in the amount area.
    var calculatorModeOverride by mutableStateOf<Boolean?>(null)
    var calculatorExpression by mutableStateOf("")
    var currentCategory = MutableStateFlow<String?>(null)
    // Editor category sheet toggle: when on (default), picking a category also
    // remembers the merchant as a locked USER rule and backfills unlocked siblings.
    var rememberMerchant = MutableStateFlow(true)
    // Selected account for the spend being edited/created. Null means "no explicit
    // choice" and resolves to the default account (see AccountBalances); the editor
    // selector displays the default account in that case.
    var currentAccountId = MutableStateFlow<Long?>(null)
    val currentPaymentMethod = MutableStateFlow<String?>(null)
    // Optional manual mood, 1..5. Null means "not selected": the save keeps the original
    // transaction's mood (edit) or leaves it for background auto-tagging (new spend).
    // Clearing an existing manual mood marks it cleared so the save drops the manual
    // override and lets the local tagger estimate it again.
    var currentMoodScore = MutableStateFlow<Int?>(null)
    var moodSelected by mutableStateOf(false)
        private set
    var moodCleared by mutableStateOf(false)
        private set
    var currentStatus = MutableStateFlow<TransactionStatus?>(null)

    fun setEditorMood(score: Int) {
        currentMoodScore.value = MoodKind.clampScore(score)
        moodSelected = true
        moodCleared = false
    }

    fun clearEditorMood() {
        currentMoodScore.value = null
        moodSelected = false
        moodCleared = true
    }

    fun setStatus(status: TransactionStatus?) {
        currentStatus.value = status
    }

    fun moodScoreForSave(): Int? = when {
        moodSelected -> currentMoodScore.value
        moodCleared -> null
        else -> editedTransaction?.moodScore
    }

    fun moodSourceForSave(): MoodSource? = when {
        moodSelected -> MoodSource.MANUAL
        moodCleared -> null
        else -> editedTransaction?.moodSource
    }

    var openNoteEditor by mutableStateOf(false)

    fun startEditingSpent(transaction: Transaction, splitNotes: Boolean = true, editNote: Boolean = false) {
        openNoteEditor = editNote
        pendingBillDraftStore.clear()
        editedTransaction = transaction
        currentSpent = transaction.value
        currentDate = transaction.date
        setSpendText(SpendText.parse(transaction.comment, transaction.note, splitNotes))
        rawSpentValue.value = tryConvertStringToNumber(transaction.value.toString()).join(third = false)
        currentCategory.value = transaction.category
        currentAccountId.value = transaction.accountId
        currentPaymentMethod.value = transaction.paymentMethod
        currentStatus.value = transaction.status
        currentMoodScore.value = transaction.moodScore.takeIf {
            transaction.moodSource == MoodSource.MANUAL
        }?.let { MoodKind.clampScore(it) }
        moodSelected = false
        moodCleared = false
        rememberMerchant.value = true

        stage.value = EditStage.EDIT_SPENT
        mode.value = EditMode.EDIT
    }

    fun selectWidgetPayment(id: Long, method: String) {
        if (stage.value != EditStage.IDLE || pendingBillDraftStore.peek() != null ||
            editedTransaction != null || currentComment.value.isNotBlank() || currentNote.isNotBlank() ||
            currentCategory.value != null || rawSpentValue.value.isNotBlank()
        ) return
        currentAccountId.value = id
        currentPaymentMethod.value = method
    }

    // Reuse only the editable fields. No source UID, receipt, rule or original date.
    fun repeatExpense(transaction: Transaction, splitNotes: Boolean = true): Boolean {
        if (stage.value != EditStage.IDLE || pendingBillDraftStore.peek() != null ||
            currentComment.value.isNotBlank() || currentNote.isNotBlank() || currentCategory.value != null ||
            transaction.type != com.danilkinkin.buckwheat.data.entities.TransactionType.SPENT ||
            transaction.isBudgetMarker || transaction.isDeleted || transaction.value.signum() <= 0
        ) return false
        mode.value = EditMode.ADD
        editedTransaction = null
        currentDate = Date()
        setSpendText(SpendText.parse(transaction.comment, transaction.note, splitNotes))
        currentCategory.value = transaction.category
        currentAccountId.value = transaction.accountId
        currentPaymentMethod.value = transaction.paymentMethod
        currentStatus.value = null
        currentMoodScore.value = null
        moodSelected = false
        moodCleared = false
        rememberMerchant.value = false
        rawSpentValue.value = transaction.value.stripTrailingZeros().toPlainString()
        modifyEditingSpent(transaction.value)
        return true
    }

    fun startCreatingSpent() {
        pendingBillDraftStore.clear()
        currentSpent = BigDecimal.ZERO
        currentCategory.value = null
        currentStatus.value = null
        currentMoodScore.value = null
        moodSelected = false
        moodCleared = false
        // The account and card can be chosen before entering the first digit.
        rememberMerchant.value = true

        stage.value = EditStage.CREATING_SPENT
    }

    fun modifyEditingSpent(value: BigDecimal) {
        currentSpent = value

        stage.value = EditStage.EDIT_SPENT
    }

    fun resetEditingSpent() {
        openNoteEditor = false
        pendingBillDraftStore.clear()
        currentSpent = BigDecimal.ZERO
        currentDate = Date()
        currentComment.value = ""
        currentNote = ""
        literalTag = null
        rawSpentValue.value = ""
        currentCategory.value = null
        currentAccountId.value = null
        currentPaymentMethod.value = null
        currentStatus.value = null
        currentMoodScore.value = null
        moodSelected = false
        moodCleared = false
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
