package com.danilkinkin.buckwheat.history

import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Versioned JSON spec for a saved History filter (P3). Pure/local-only; no schema copy.
 * Unknown fields are ignored by [fromJson] for forward compatibility.
 */
data class SavedFilterSpec(
    val searchQuery: String = "",
    val amountMin: String? = null,
    val amountMax: String? = null,
    val categoryKey: String? = null,
    val dateFrom: String? = null,
    val dateTo: String? = null,
    val tagWords: String = "",
    val budgetOnly: Boolean = false,
    val showAllPeriods: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("v", 1)
        .put("searchQuery", searchQuery)
        .put("amountMin", amountMin)
        .put("amountMax", amountMax)
        .put("categoryKey", categoryKey)
        .put("dateFrom", dateFrom)
        .put("dateTo", dateTo)
        .put("tagWords", tagWords)
        .put("budgetOnly", budgetOnly)
        .put("showAllPeriods", showAllPeriods)

    fun toJsonString(): String = toJson().toString()

    fun amountMinDecimal(): BigDecimal? = amountMin?.takeIf { it.isNotBlank() }?.let { runCatching { BigDecimal(it) }.getOrNull() }
    fun amountMaxDecimal(): BigDecimal? = amountMax?.takeIf { it.isNotBlank() }?.let { runCatching { BigDecimal(it) }.getOrNull() }
    fun dateFromLocal(): LocalDate? = dateFrom?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    fun dateToLocal(): LocalDate? = dateTo?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    companion object {
        fun fromJsonString(raw: String): SavedFilterSpec = runCatching {
            val o = JSONObject(raw)
            SavedFilterSpec(
                searchQuery = o.optString("searchQuery", ""),
                amountMin = o.optNullableString("amountMin"),
                amountMax = o.optNullableString("amountMax"),
                categoryKey = o.optNullableString("categoryKey"),
                dateFrom = o.optNullableString("dateFrom"),
                dateTo = o.optNullableString("dateTo"),
                tagWords = o.optString("tagWords", ""),
                budgetOnly = o.optBoolean("budgetOnly", false),
                showAllPeriods = o.optBoolean("showAllPeriods", false),
            )
        }.getOrDefault(SavedFilterSpec())

        private fun JSONObject.optNullableString(key: String): String? {
            if (!has(key) || isNull(key)) return null
            val value = optString(key, "")
            return value.takeIf { it.isNotBlank() && it != "null" }
        }
    }
}
