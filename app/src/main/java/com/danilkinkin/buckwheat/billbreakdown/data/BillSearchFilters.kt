package com.danilkinkin.buckwheat.billbreakdown.data

import java.util.Date

// Filters for the item history/search sheet. Strings are raw user input; the DAO
// receives them through escapeLike so % and _ are matched literally.
data class BillSearchFilters(
    val query: String = "",
    val merchant: String = "",
    val start: Date? = null,
    val end: Date? = null,
    val categories: List<String> = emptyList(),
    val verifiedOnly: Boolean = false,
)

data class DateRange(val start: Date, val end: Date)

// Escapes LIKE wildcards (backslash first), mirroring TransactionDao.searchByComment.
fun escapeLike(raw: String): String =
    raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
