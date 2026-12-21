package com.danilkinkin.buckwheat.billbreakdown

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.billbreakdown.data.BillImageStore
import com.danilkinkin.buckwheat.billbreakdown.data.BillItemRow
import com.danilkinkin.buckwheat.billbreakdown.data.BillRepository
import com.danilkinkin.buckwheat.billbreakdown.data.BillSearchFilters
import com.danilkinkin.buckwheat.billbreakdown.data.normalizeDayRange
import com.danilkinkin.buckwheat.data.entities.Transaction
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Date
import javax.inject.Inject

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class BillHistoryViewModel @Inject constructor(
    private val billRepository: BillRepository,
    private val imageStore: BillImageStore,
) : ViewModel() {

    private val _filters = MutableStateFlow(BillSearchFilters())
    val filters: StateFlow<BillSearchFilters> = _filters.asStateFlow()

    private val pageLimit = MutableStateFlow(PAGE_SIZE)

    // Null until the first query emits, so the UI can tell "loading" from "empty".
    val items: StateFlow<List<BillItemRow>?> = combine(
        _filters.debounce(QUERY_DEBOUNCE_MS),
        pageLimit,
    ) { filters, limit -> filters to limit }
        .flatMapLatest { (filters, limit) -> billRepository.search(filters, limit = limit) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val merchants: StateFlow<List<String>> = billRepository.merchants()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categories: StateFlow<List<String>> = billRepository.usedCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _openedParent = MutableStateFlow<Transaction?>(null)
    val openedParent: StateFlow<Transaction?> = _openedParent.asStateFlow()

    private val _parentMissing = MutableStateFlow(false)
    val parentMissing: StateFlow<Boolean> = _parentMissing.asStateFlow()

    // Adds the wallet/sheet entry arguments once per sheet instance.
    fun applyInitialArgs(query: String?, merchant: String?, category: String?) {
        if (query == null && merchant == null && category == null) return
        _filters.update {
            it.copy(
                query = query ?: it.query,
                merchant = merchant ?: it.merchant,
                categories = if (category.isNullOrBlank()) it.categories else listOf(category),
            )
        }
        resetPage()
    }

    fun setQuery(query: String) = update { it.copy(query = query) }

    fun setMerchant(merchant: String) = update {
        it.copy(merchant = if (it.merchant == merchant) "" else merchant)
    }

    fun toggleCategory(category: String) = update {
        it.copy(
            categories = if (category in it.categories) {
                it.categories - category
            } else {
                it.categories + category
            },
        )
    }

    fun setDateRange(start: Date?, end: Date?) {
        val (from, to) = normalizeDayRange(start, end)
        update { it.copy(start = from, end = to) }
    }

    fun setVerifiedOnly(verified: Boolean) = update { it.copy(verifiedOnly = verified) }

    fun clearFilters() {
        _filters.value = BillSearchFilters()
        resetPage()
    }

    fun loadMore() {
        val current = items.value ?: return
        if (current.size >= pageLimit.value) pageLimit.update { it + PAGE_SIZE }
    }

    fun openParent(uid: Int) {
        viewModelScope.launch {
            val parent = billRepository.parent(uid)
            if (parent == null) _parentMissing.value = true else _openedParent.value = parent
        }
    }

    fun consumeOpenedParent() {
        _openedParent.value = null
    }

    fun consumeParentMissing() {
        _parentMissing.value = false
    }

    fun receiptFile(relativePath: String?): File? = relativePath?.let { imageStore.resolve(it) }

    // Deletes every stored receipt image; bill rows and their items are untouched.
    fun clearReceipts() {
        viewModelScope.launch { imageStore.clearAll() }
    }

    private fun update(transform: (BillSearchFilters) -> BillSearchFilters) {
        _filters.update(transform)
        resetPage()
    }

    private fun resetPage() {
        pageLimit.value = PAGE_SIZE
    }

    companion object {
        const val PAGE_SIZE = 100
        private const val QUERY_DEBOUNCE_MS = 300L
    }
}
