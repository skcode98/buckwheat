package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.categoryTotals
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

data class ProfileTopItem(
    val label: String,
    val total: BigDecimal,
    val count: Int,
)

data class ProfileBiggestSpend(
    val label: String,
    val amount: BigDecimal,
    val date: LocalDate,
)

data class ProfileStats(
    val memberSince: LocalDate?,
    val daysManaged: Long,
    val totalSpend: BigDecimal,
    val topItems: List<ProfileTopItem>,
    val topCategory: Pair<CategoryKey, BigDecimal>?,
    val biggestSpend: ProfileBiggestSpend?,
    val topMonths: List<Pair<YearMonth, BigDecimal>>,
) {
    companion object {
        val EMPTY = ProfileStats(
            memberSince = null,
            daysManaged = 0L,
            totalSpend = BigDecimal.ZERO,
            topItems = emptyList(),
            topCategory = null,
            biggestSpend = null,
            topMonths = emptyList(),
        )
    }
}

/**
 * All-time summary for the profile page, from every positive spend ever recorded.
 * Caller merges active + archived (deduped) rows; this stays pure and unit-testable.
 */
fun buildProfileStats(
    spends: List<Transaction>,
    today: LocalDate = LocalDate.now(),
): ProfileStats {
    val zone = ZoneId.systemDefault()
    // Synthetic budget-marker rows mirror the budget, not real spending. Exclude them
    // defensively here so every all-time figure (total, top months, items, category,
    // biggest) only sees genuine spends.
    val valid = spends.filter {
        !it.isBudgetMarker && it.type == TransactionType.SPENT && it.value > BigDecimal.ZERO
    }
    if (valid.isEmpty()) return ProfileStats.EMPTY

    fun localDate(tx: Transaction): LocalDate =
        tx.date.toInstant().atZone(zone).toLocalDate()

    val memberSince = valid.minOf { localDate(it) }
    val daysManaged = (ChronoUnit.DAYS.between(memberSince, today) + 1).coerceAtLeast(1L)
    val totalSpend = valid.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }

    // Top items: group by comment ignoring case/blanks; blank comments fall back to stored category.
    val byItem = linkedMapOf<String, ProfileTopItem>()
    valid.forEach { tx ->
        val raw = tx.comment.trim().ifBlank { tx.category?.trim().orEmpty() }
        if (raw.isBlank()) return@forEach
        val key = raw.lowercase(Locale.ROOT)
        val current = byItem[key]
        byItem[key] = if (current == null) {
            ProfileTopItem(label = raw, total = tx.value, count = 1)
        } else {
            current.copy(total = current.total + tx.value, count = current.count + 1)
        }
    }
    val topItems = byItem.values
        .sortedWith(compareByDescending<ProfileTopItem> { it.total }.thenBy { it.label.lowercase(Locale.ROOT) })
        .take(3)

    val topCategory = categoryTotals(valid).maxByOrNull { it.second }

    val biggestTx = valid.maxByOrNull { it.value }
    val biggestSpend = biggestTx?.let { tx ->
        ProfileBiggestSpend(
            label = tx.comment.trim().ifBlank { tx.category?.trim().orEmpty() },
            amount = tx.value,
            date = localDate(tx),
        )
    }

    val byMonth = linkedMapOf<YearMonth, BigDecimal>()
    valid.forEach { tx ->
        val month = YearMonth.from(localDate(tx))
        byMonth[month] = (byMonth[month] ?: BigDecimal.ZERO) + tx.value
    }
    val topMonths = byMonth.entries
        .sortedWith(compareByDescending<Map.Entry<YearMonth, BigDecimal>> { it.value }.thenByDescending { it.key })
        .take(3)
        .map { it.key to it.value }

    return ProfileStats(
        memberSince = memberSince,
        daysManaged = daysManaged,
        totalSpend = totalSpend,
        topItems = topItems,
        topCategory = topCategory,
        biggestSpend = biggestSpend,
        topMonths = topMonths,
    )
}
