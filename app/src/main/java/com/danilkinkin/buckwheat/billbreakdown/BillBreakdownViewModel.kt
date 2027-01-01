package com.danilkinkin.buckwheat.billbreakdown

import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import com.danilkinkin.buckwheat.R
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
import com.danilkinkin.buckwheat.di.SpendsRepository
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

enum class BillStage { IDLE, LOADING, PROCESSING, REVIEW, PENDING_SAVE, SAVED, ERROR }

// What the Save button should do for the current sheet state. Kept pure so the
// silent-dead-button cases (no parent, no draft) are covered by unit tests.
internal enum class BillSaveRoute { MISSING_DRAFT, ATTACH_PENDING, REPLACE_EXISTING, SAVE_NEW, MISSING_PARENT }

// PENDING_SAVE means the staged image now belongs to the pending draft, so
// discarding the sheet must leave the file for the expense save.
internal fun discardDeletesStagedImage(stage: BillStage): Boolean = stage != BillStage.PENDING_SAVE

internal fun billSaveRoute(
    hasDraft: Boolean,
    pendingMode: Boolean,
    hasExistingBill: Boolean,
    hasParent: Boolean,
): BillSaveRoute = when {
    !hasDraft -> BillSaveRoute.MISSING_DRAFT
    pendingMode -> BillSaveRoute.ATTACH_PENDING
    // An existing bill can be edited even when its parent expense is gone;
    // replaceDraft only needs the bill row.
    hasExistingBill -> BillSaveRoute.REPLACE_EXISTING
    hasParent -> BillSaveRoute.SAVE_NEW
    else -> BillSaveRoute.MISSING_PARENT
}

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
    @StringRes val errorRes: Int? = null,
    val saving: Boolean = false,
    val knownCategories: List<String> = emptyList(),
)

internal fun pendingBillState(pending: PendingBillDraft?) = BillUiState(
    stage = if (pending == null) BillStage.IDLE else BillStage.REVIEW,
    pendingMode = true,
    draft = pending?.draft,
    stagedImage = pending?.stagedImage,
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
    private val spendsRepository: SpendsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(BillUiState())
    val state: StateFlow<BillUiState> = _state.asStateFlow()

    private var scanJob: Job? = null

    fun load(transactionUid: Int) {
        // The lookups below are async: show LOADING so an existing bill is not
        // rendered as the IDLE scan/upload screen first, and surface failures
        // instead of leaving that wrong screen up.
        _state.value = _state.value.copy(stage = BillStage.LOADING)
        viewModelScope.launch {
            _state.value = try {
                val parent = billRepository.parent(transactionUid)
                val existing = billRepository.billFor(transactionUid).firstOrNull()
                val draft = existing?.toDraft()
                BillUiState(
                    parent = parent,
                    existingBill = existing,
                    stage = if (existing != null) BillStage.REVIEW else BillStage.IDLE,
                    draft = draft,
                    reconciliation = draft?.let { reconciliationFor(it, parent?.value) },
                    knownCategories = categoryNames(),
                )
            } catch (e: Exception) {
                Log.e("BillBreakdown", "load($transactionUid) failed", e)
                _state.value.copy(stage = BillStage.ERROR, error = null, errorRes = R.string.bill_error_load)
            }
        }
    }

    fun loadPending() {
        val pending = pendingBillDraftStore.peek()
        _state.value = BillUiState(stage = BillStage.LOADING, pendingMode = true)
        viewModelScope.launch {
            _state.value = pendingBillState(pending).copy(knownCategories = categoryNames())
        }
    }

    fun onImagePicked(uri: Uri) {
        val staged = imageStore.stage(uri)
        if (staged == null) {
            _state.value = _state.value.copy(stage = BillStage.ERROR, error = null, errorRes = R.string.bill_error_image)
            return
        }
        _state.value = _state.value.copy(stage = BillStage.PROCESSING, stagedImage = staged, error = null, errorRes = null)
        scanStaged(staged)
    }

    fun retryOcr() {
        val staged = _state.value.stagedImage
        if (staged == null) {
            enterManual()
            return
        }
        _state.value = _state.value.copy(stage = BillStage.PROCESSING, error = null, errorRes = null)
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
        _state.value = current.copy(stage = BillStage.REVIEW, draft = draft, scanSource = null, error = null, errorRes = null)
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

    fun attachPending(verified: Boolean = false) {
        val current = _state.value
        val draft = current.draft ?: return
        val savedUid = pendingBillDraftStore.peek()?.savedTransactionUid
        pendingBillDraftStore.set(PendingBillDraft(draft, current.stagedImage, verified, savedUid))
        _state.value = current.copy(stage = BillStage.PENDING_SAVE)
    }

    // A bill always belongs to an expense, but the sheet can be opened before that
    // expense exists. In that case Save must never be a silent no-op: it hands the
    // draft to the pending store (attached when the expense is saved) and shows the
    // ready message. Failures stay on the review screen with the real reason so the
    // user can fix the item instead of losing the draft.
    fun save(verify: Boolean) {
        val current = _state.value
        if (current.saving) return
        val draft = current.draft
        val existing = current.existingBill
        val parent = current.parent
        when (billSaveRoute(draft != null, current.pendingMode, existing != null, parent != null)) {
            BillSaveRoute.MISSING_DRAFT -> {
                _state.value = current.copy(stage = BillStage.ERROR, error = null, errorRes = R.string.bill_error_empty)
                return
            }
            BillSaveRoute.ATTACH_PENDING -> {
                attachPending(verified = verify)
                return
            }
            BillSaveRoute.MISSING_PARENT -> {
                _state.value = current.copy(
                    stage = BillStage.REVIEW,
                    error = null,
                    errorRes = R.string.bill_error_parent,
                )
                return
            }
            BillSaveRoute.REPLACE_EXISTING, BillSaveRoute.SAVE_NEW -> Unit
        }
        val parentUid = parent?.uid
        val approvedDraft = draft ?: return
        val saveParentUid = if (existing == null) {
            parentUid ?: run {
                _state.value = current.copy(
                    stage = BillStage.REVIEW,
                    error = null,
                    errorRes = R.string.bill_error_parent,
                )
                return
            }
        } else {
            null
        }
        _state.value = current.copy(saving = true, error = null, errorRes = null)
        viewModelScope.launch {
            val result = try {
                if (existing != null) {
                    billRepository.replaceDraft(existing.detail.id, approvedDraft, verify)
                } else {
                    val uid = saveParentUid ?: run {
                        _state.value = _state.value.copy(
                            saving = false,
                            stage = BillStage.REVIEW,
                            error = null,
                            errorRes = R.string.bill_error_parent,
                        )
                        return@launch
                    }
                    billRepository.saveDraft(uid, approvedDraft, current.stagedImage, verify)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
            val reason = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
            _state.value = _state.value.copy(
                saving = false,
                stage = if (result.isSuccess) BillStage.SAVED else BillStage.REVIEW,
                error = if (result.isSuccess) null else reason,
                errorRes = if (result.isFailure && reason == null) R.string.bill_error_save else null,
            )
        }
    }

    fun discard() {
        scanJob?.cancel()
        // In PENDING_SAVE the staged image was handed to PendingBillDraftStore:
        // the expense save still needs that file, so Done must not delete it.
        val current = _state.value
        if (discardDeletesStagedImage(current.stage) && current.stagedImage != pendingBillDraftStore.peek()?.stagedImage) {
            _state.value.stagedImage?.let(imageStore::deleteStaged)
        }
        _state.value = if (current.pendingMode) pendingBillState(null) else BillUiState()
    }

    private fun scanStaged(file: File) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val parent = _state.value.parent
            val knownCategories = categoryNames()
            // Error boundary: OCR/engine/native failures must land on the ERROR stage
            // instead of killing the process through the default handler.
            val outcome = try {
                receiptScanner.scan(
                    uri = Uri.fromFile(file),
                    fallbackMerchant = null,
                    fallbackDate = Date(),
                    parentCategory = parent?.category,
                    customCategories = knownCategories,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.value = _state.value.copy(
                    stage = BillStage.ERROR,
                    error = null,
                    errorRes = R.string.bill_error_read,
                )
                return@launch
            }
            val draft = outcome.draft
            _state.value = _state.value.copy(
                stage = if (draft == null) BillStage.ERROR else BillStage.REVIEW,
                draft = draft,
                scanSource = outcome.source,
                error = outcome.aiError,
                errorRes = if (outcome.aiError == null && outcome.source == BillScanSource.FAILED) R.string.bill_error_read else null,
                reconciliation = draft?.let { reconciliationFor(it, _state.value.parent?.value) },
                knownCategories = knownCategories,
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

    // Saved custom categories feed both the item-category suggestion and the
    // picker, so a scanned item can bind to a category the user actually uses.
    private suspend fun categoryNames(): List<String> =
        spendsRepository.getAllCategories().firstOrNull().orEmpty()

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
