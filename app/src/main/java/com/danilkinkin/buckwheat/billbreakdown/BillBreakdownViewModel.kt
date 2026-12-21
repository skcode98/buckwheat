package com.danilkinkin.buckwheat.billbreakdown

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.billbreakdown.data.BillImageStore
import com.danilkinkin.buckwheat.billbreakdown.data.BillItem
import com.danilkinkin.buckwheat.billbreakdown.data.BillRepository
import com.danilkinkin.buckwheat.billbreakdown.data.BillWithItems
import com.danilkinkin.buckwheat.billbreakdown.data.PendingBillDraft
import com.danilkinkin.buckwheat.billbreakdown.data.PendingBillDraftStore
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillDraft
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillItemDraft
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillReceiptScanner
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillScanSource
import com.danilkinkin.buckwheat.billbreakdown.ocr.withLineTotal
import com.danilkinkin.buckwheat.billbreakdown.util.BillReconciliation
import com.danilkinkin.buckwheat.billbreakdown.util.reconcile
import com.danilkinkin.buckwheat.data.entities.Transaction
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.io.File
import java.math.BigDecimal
import java.util.Date
import javax.inject.Inject

enum class BillStage { IDLE, PROCESSING, REVIEW, PENDING_SAVE, SAVED, ERROR }

data class BillUiState(
    val parent: Transaction? = null,
    val existingBill: BillWithItems? = null,
    val stage: BillStage = BillStage.IDLE,
    val pendingMode: Boolean = false,
    val draft: BillDraft? = null,
    val scanSource: BillScanSource? = null,
    val stagedImage: File? = null,
    val reconciliation: BillReconciliation? = null,
    val error: String? = null,
    val saving: Boolean = false,
)

// One bill per parent expense. The parent transaction stays the only financial
// source of truth: this ViewModel never writes a transaction, it only reads the
// parent and saves bill rows.
@HiltViewModel
class BillBreakdownViewModel @Inject constructor(
    private val billRepository: BillRepository,
    private val pendingBillDraftStore: PendingBillDraftStore,
    private val receiptScanner: BillReceiptScanner,
    private val imageStore: BillImageStore,
) : ViewModel() {

    private val _state = MutableStateFlow(BillUiState())
    val state: StateFlow<BillUiState> = _state.asStateFlow()

    private var scanJob: Job? = null

    fun load(transactionUid: Int) {
        viewModelScope.launch {
            val parent = billRepository.parent(transactionUid)
            val existing = billRepository.billFor(transactionUid).firstOrNull()
            val draft = existing?.toDraft()
            _state.value = BillUiState(
                parent = parent,
                existingBill = existing,
                stage = if (existing != null) BillStage.REVIEW else BillStage.IDLE,
                draft = draft,
                reconciliation = draft?.let { reconciliationFor(it, parent?.value) },
            )
        }
    }

    fun loadPending() {
        val pending = pendingBillDraftStore.peek() ?: return
        _state.value = BillUiState(
            stage = BillStage.REVIEW,
            pendingMode = true,
            draft = pending.draft,
            stagedImage = pending.stagedImage,
        )
    }

    fun onImagePicked(uri: Uri) {
        val staged = imageStore.stage(uri)
        if (staged == null) {
            _state.value = _state.value.copy(stage = BillStage.ERROR, error = "Could not read the image")
            return
        }
        _state.value = _state.value.copy(stage = BillStage.PROCESSING, stagedImage = staged, error = null)
        scanStaged(staged)
    }

    fun retryOcr() {
        val staged = _state.value.stagedImage
        if (staged == null) {
            enterManual()
            return
        }
        _state.value = _state.value.copy(stage = BillStage.PROCESSING, error = null)
        scanStaged(staged)
    }

    fun enterManual() {
        val current = _state.value
        val draft = BillDraft(
            merchantName = current.parent?.comment?.takeIf { it.isNotBlank() },
            billDate = Date(),
            extractedTotal = null,
            subtotal = null,
            taxTotal = null,
            discountTotal = null,
            items = emptyList(),
        )
        _state.value = current.copy(stage = BillStage.REVIEW, draft = draft, scanSource = null, error = null)
    }

    fun updateMerchant(name: String) = editDraft { it.copy(merchantName = name.ifBlank { null }) }

    fun updateDate(date: Date) = editDraft { it.copy(billDate = date) }

    fun updateTotal(value: BigDecimal?) = editDraft { it.copy(extractedTotal = value) }

    fun updateTax(value: BigDecimal?) = editDraft { it.copy(taxTotal = value) }

    fun updateDiscount(value: BigDecimal?) = editDraft { it.copy(discountTotal = value) }

    fun updateItem(tempId: String, name: String? = null, quantity: BigDecimal? = null, unitPrice: BigDecimal? = null, lineTotal: BigDecimal? = null) =
        editDraft { draft ->
            draft.copy(
                items = draft.items.map { item ->
                    if (item.tempId != tempId) item
                    else item.copy(
                        itemName = name ?: item.itemName,
                        quantity = quantity ?: item.quantity,
                        unitPrice = unitPrice ?: item.unitPrice,
                        lineTotal = lineTotal ?: item.lineTotal,
                    )
                },
            )
        }

    // Amount is the one editable money field in the item row. Unit price follows
    // from it and the item quantity so the saved row stays internally consistent.
    fun updateItemLineTotal(tempId: String, lineTotal: BigDecimal) = editDraft { draft ->
        draft.copy(
            items = draft.items.map { item ->
                if (item.tempId == tempId) item.withLineTotal(lineTotal) else item
            },
        )
    }

    fun addBlankItem() = editDraft { draft ->
        if (draft.items.size >= 50) draft
        else draft.copy(
            items = draft.items + BillItemDraft(
                itemName = "",
                unitPrice = BigDecimal.ZERO,
                lineTotal = BigDecimal.ZERO,
            ),
        )
    }

    fun removeItem(tempId: String) = editDraft { draft ->
        draft.copy(items = draft.items.filterNot { it.tempId == tempId })
    }

    fun setCategory(tempId: String, category: String?) = editDraft { draft ->
        draft.copy(
            items = draft.items.map { item ->
                if (item.tempId == tempId) item.copy(suggestedCategory = category) else item
            },
        )
    }

    fun attachPending() {
        val current = _state.value
        val draft = current.draft ?: return
        pendingBillDraftStore.set(PendingBillDraft(draft, current.stagedImage, verified = false))
        _state.value = current.copy(stage = BillStage.PENDING_SAVE)
    }

    fun save(verify: Boolean) {
        val current = _state.value
        val draft = current.draft ?: return
        val parent = current.parent ?: return
        if (current.saving) return
        _state.value = current.copy(saving = true, error = null)
        viewModelScope.launch {
            val success = if (current.existingBill != null) {
                billRepository.replaceDraft(current.existingBill.detail.id, draft, verify).isSuccess
            } else {
                billRepository.saveDraft(parent.uid, draft, current.stagedImage, verify).isSuccess
            }
            _state.value = _state.value.copy(
                saving = false,
                stage = if (success) BillStage.SAVED else BillStage.ERROR,
                error = if (success) null else "Could not save the bill",
            )
        }
    }

    fun discard() {
        scanJob?.cancel()
        _state.value.stagedImage?.let(imageStore::deleteStaged)
        _state.value = BillUiState()
    }

    private fun scanStaged(file: File) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val parent = _state.value.parent
            // Error boundary: OCR/engine/native failures must land on the ERROR stage
            // instead of killing the process through the default handler.
            val outcome = try {
                receiptScanner.scan(
                    uri = Uri.fromFile(file),
                    fallbackMerchant = null,
                    fallbackDate = Date(),
                    parentCategory = parent?.category,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.value = _state.value.copy(
                    stage = BillStage.ERROR,
                    error = "Could not read the receipt",
                )
                return@launch
            }
            val draft = outcome.draft
            _state.value = _state.value.copy(
                stage = if (draft == null) BillStage.ERROR else BillStage.REVIEW,
                draft = draft,
                scanSource = outcome.source,
                error = outcome.aiError
                    ?: if (outcome.source == BillScanSource.FAILED) "Could not read the receipt" else null,
                reconciliation = draft?.let { reconciliationFor(it, _state.value.parent?.value) },
            )
        }
    }

    private fun editDraft(transform: (BillDraft) -> BillDraft) {
        val current = _state.value
        val draft = current.draft ?: return
        val updated = transform(draft)
        _state.value = current.copy(
            draft = updated,
            reconciliation = reconciliationFor(updated, current.parent?.value),
        )
    }

    private fun reconciliationFor(draft: BillDraft, parentAmount: BigDecimal?): BillReconciliation? {
        val amount = parentAmount ?: return null
        val items = draft.items.map { item ->
            BillItem(
                billDetailId = 0,
                itemName = item.itemName,
                quantity = item.quantity,
                unitPrice = item.unitPrice,
                lineTotal = item.lineTotal,
            )
        }
        return reconcile(amount, items, draft.taxTotal, draft.discountTotal)
    }

    private fun BillWithItems.toDraft() = BillDraft(
        merchantName = detail.merchantName,
        billDate = detail.billDate,
        extractedTotal = detail.extractedTotal,
        subtotal = detail.subtotal,
        taxTotal = detail.taxTotal,
        discountTotal = detail.discountTotal,
        items = items.map { item ->
            BillItemDraft(
                tempId = item.id.toString(),
                itemName = item.itemName,
                quantity = item.quantity,
                unitPrice = item.unitPrice,
                lineTotal = item.lineTotal,
                suggestedCategory = item.category,
                confidenceScore = item.confidenceScore,
            )
        },
    )
}
