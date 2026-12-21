package com.danilkinkin.buckwheat.billbreakdown.data

import java.util.Calendar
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

data class DateRange(val start: Date? = null, val end: Date? = null)

// Escapes LIKE wildcards (backslash first), mirroring TransactionDao.searchByComment.
fun escapeLike(raw: String): String =
    raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

// A date picked in the UI means a whole local day, not the instant 00:00. Queries
// therefore run over the half-open interval [startOfDay, startOfNextDay) so the
// selected end day stays inclusive no matter what time the bill was saved at.
fun Date.startOfDay(): Date = Calendar.getInstance().apply {
    time = this@startOfDay
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.time

fun Date.startOfNextDay(): Date = Calendar.getInstance().apply {
    time = this@startOfNextDay
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    add(Calendar.DAY_OF_MONTH, 1)
}.time

// Keeps From/To ordered: a From later than To is treated as the same range
// reversed instead of silently matching nothing.
fun normalizeDayRange(start: Date?, end: Date?): Pair<Date?, Date?> =
    if (start != null && end != null && start.after(end)) end to start else start to end
