package com.danilkinkin.buckwheat.billbreakdown

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.billbreakdown.data.BillCategoryTotal
import com.danilkinkin.buckwheat.billbreakdown.data.BillItemRow
import com.danilkinkin.buckwheat.billbreakdown.data.BillMerchantTotal
import com.danilkinkin.buckwheat.billbreakdown.data.BillMonthTotal
import com.danilkinkin.buckwheat.billbreakdown.data.BillRepository
import com.danilkinkin.buckwheat.billbreakdown.data.DateRange
import com.danilkinkin.buckwheat.billbreakdown.data.FrequentItem
import com.danilkinkin.buckwheat.billbreakdown.data.categoryTotals
import com.danilkinkin.buckwheat.billbreakdown.data.frequentItems
import com.danilkinkin.buckwheat.billbreakdown.data.merchantTotals
import com.danilkinkin.buckwheat.billbreakdown.data.monthlyTotals
import com.danilkinkin.buckwheat.billbreakdown.data.normalizeDayRange
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.math.BigDecimal
import java.util.Date
import javax.inject.Inject

data class BillAnalyticsSummary(
    val total: BigDecimal,
    val itemCount: Int,
    val receiptCount: Int,
    val verifiedCount: Int,
)

data class BillAnalyticsData(
    val summary: BillAnalyticsSummary = BillAnalyticsSummary(BigDecimal.ZERO, 0, 0, 0),
    val categories: List<BillCategoryTotal> = emptyList(),
    val frequent: List<FrequentItem> = emptyList(),
    val merchants: List<BillMerchantTotal> = emptyList(),
    val months: List<BillMonthTotal> = emptyList(),
) {
    val isEmpty: Boolean get() = summary.itemCount == 0
}

// Read-only analytics over saved bill items. Never touches expense totals:
// rows come from bill_items joined to bill_details only.
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BillAnalyticsViewModel @Inject constructor(
    private val billRepository: BillRepository,
) : ViewModel() {

    // No bounds means all time, matching the clear-filters state of the bills list.
    private val _range = MutableStateFlow(DateRange())
    val range: StateFlow<DateRange> = _range

    private val _verifiedOnly = MutableStateFlow(false)
    val verifiedOnly: StateFlow<Boolean> = _verifiedOnly

    // Null until the first query emits, so the sheet can tell "loading" from "empty".
    val data: StateFlow<BillAnalyticsData?> =
        combine(_range, _verifiedOnly) { range, verifiedOnly -> range to verifiedOnly }
            .flatMapLatest { (range, verifiedOnly) ->
                billRepository.analytics(range).map { rows ->
                    val filtered = if (verifiedOnly) {
                        rows.filter { it.verificationStatus == VERIFIED }
                    } else {
                        rows
                    }
                    BillAnalyticsData(
                        summary = BillAnalyticsSummary(
                            total = filtered.fold(BigDecimal.ZERO) { acc, row -> acc + row.item.lineTotal },
                            itemCount = filtered.size,
                            receiptCount = filtered.count { !it.receiptImagePath.isNullOrBlank() },
                            verifiedCount = filtered.count { it.verificationStatus == VERIFIED },
                        ),
                        categories = categoryTotals(filtered),
                        frequent = frequentItems(filtered, FREQUENT_LIMIT),
                        merchants = merchantTotals(filtered),
                        months = monthlyTotals(filtered),
                    )
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setRange(start: Date?, end: Date?) {
        val (from, to) = normalizeDayRange(start, end)
        _range.value = DateRange(start = from, end = to)
    }

    fun setVerifiedOnly(value: Boolean) {
        _verifiedOnly.value = value
    }

    fun clearFilters() {
        _range.value = DateRange()
        _verifiedOnly.value = false
    }

    private companion object {
        const val FREQUENT_LIMIT = 5
        val VERIFIED = com.danilkinkin.buckwheat.billbreakdown.data.BillVerificationStatus.VERIFIED.name
    }
}
