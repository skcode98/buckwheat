package com.danilkinkin.buckwheat.billbreakdown.data

import java.math.BigDecimal
import java.util.Calendar

// Pure aggregators over BillItemRow lists. SQLite SUM on TEXT money would coerce to
// REAL and lose precision, so aggregation happens in Kotlin with BigDecimal.

data class BillCategoryTotal(val category: String, val total: BigDecimal, val itemCount: Int)
data class FrequentItem(val name: String, val count: Int, val total: BigDecimal)
data class BillMerchantTotal(val merchant: String, val total: BigDecimal, val itemCount: Int)
data class BillMonthTotal(val yearMonth: String, val total: BigDecimal, val itemCount: Int)

fun categoryTotals(rows: List<BillItemRow>): List<BillCategoryTotal> =
    rows.groupBy { it.item.category.orEmpty() }
        .map { (category, items) ->
            BillCategoryTotal(
                category = category,
                total = items.fold(BigDecimal.ZERO) { acc, row -> acc + row.item.lineTotal },
                itemCount = items.size,
            )
        }
        .sortedByDescending { it.total }

fun frequentItems(rows: List<BillItemRow>, limit: Int): List<FrequentItem> =
    rows.groupBy { it.item.itemName.trim() }
        .filterKeys { it.isNotEmpty() }
        .map { (name, items) ->
            FrequentItem(
                name = name,
                count = items.size,
                total = items.fold(BigDecimal.ZERO) { acc, row -> acc + row.item.lineTotal },
            )
        }
        .sortedWith(compareByDescending<FrequentItem> { it.count }.thenByDescending { it.total })
        .take(limit)

fun merchantTotals(rows: List<BillItemRow>): List<BillMerchantTotal> =
    rows.groupBy { it.merchantName.orEmpty() }
        .map { (merchant, items) ->
            BillMerchantTotal(
                merchant = merchant,
                total = items.fold(BigDecimal.ZERO) { acc, row -> acc + row.item.lineTotal },
                itemCount = items.size,
            )
        }
        .sortedByDescending { it.total }

fun monthlyTotals(rows: List<BillItemRow>): List<BillMonthTotal> {
    val calendar = Calendar.getInstance()
    return rows.groupBy { row ->
        calendar.time = row.billDate
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH) + 1
        "$year-" + month.toString().padStart(2, '0')
    }
        .map { (yearMonth, items) ->
            BillMonthTotal(
                yearMonth = yearMonth,
                total = items.fold(BigDecimal.ZERO) { acc, row -> acc + row.item.lineTotal },
                itemCount = items.size,
            )
        }
        .sortedBy { it.yearMonth }
}
