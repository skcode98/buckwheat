package com.danilkinkin.buckwheat.accounts

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Pure per-account activity math behind the account detail sheet: what one transaction
// does to one account, which rows belong to it, and the month/trend buckets. Same
// legacy rule as AccountBalances: a null account id belongs to the default account.
object AccountActivity {

    // Net effect of one transaction on the given account: income +, spend -, transfer
    // -value from the source and +value to the destination.
    fun effectFor(transaction: Transaction, accountId: Long, defaultAccountId: Long?): BigDecimal {
        fun resolves(id: Long?): Boolean = (id ?: defaultAccountId) == accountId
        return when (transaction.type) {
            TransactionType.INCOME -> if (resolves(transaction.accountId)) transaction.value else BigDecimal.ZERO
            TransactionType.SPENT -> if (resolves(transaction.accountId)) -transaction.value else BigDecimal.ZERO
            TransactionType.SET_DAILY_BUDGET -> BigDecimal.ZERO
            TransactionType.TRANSFER -> {
                var effect = BigDecimal.ZERO
                if (resolves(transaction.accountId)) effect -= transaction.value
                if (resolves(transaction.toAccountId)) effect += transaction.value
                effect
            }
        }
    }

    fun involves(transaction: Transaction, accountId: Long, defaultAccountId: Long?): Boolean {
        val source = transaction.accountId ?: defaultAccountId
        val destination = transaction.toAccountId ?: defaultAccountId
        return when (transaction.type) {
            TransactionType.TRANSFER -> source == accountId || destination == accountId
            TransactionType.SET_DAILY_BUDGET -> false
            else -> source == accountId
        }
    }

    fun rowsFor(
        transactions: List<Transaction>,
        accountId: Long,
        defaultAccountId: Long?,
    ): List<Transaction> = transactions
        .filter { involves(it, accountId, defaultAccountId) }
        .sortedByDescending { it.date }

    // Rows of the calendar month containing [now].
    fun thisMonth(rows: List<Transaction>, now: Date = Date()): List<Transaction> {
        val calendar = Calendar.getInstance().apply {
            time = now
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = calendar.timeInMillis
        calendar.add(Calendar.MONTH, 1)
        val end = calendar.timeInMillis
        return rows.filter { it.date.time in start until end }
    }

    fun spendingByAccount(rows: List<Transaction>, defaultAccountId: Long?, month: Date): Map<Long, BigDecimal> =
        buildMap {
            for (row in thisMonth(rows, month)) {
                if (row.isBudgetMarker || row.type != TransactionType.SPENT) continue
                val id = row.accountId ?: defaultAccountId ?: continue
                put(id, (get(id) ?: BigDecimal.ZERO) + row.value)
            }
        }

    // Newest-first list of (month label, net) for the last [months] months ending at [now].
    fun monthlyNet(
        rows: List<Transaction>,
        accountId: Long,
        defaultAccountId: Long?,
        months: Int,
        now: Date = Date(),
        locale: Locale = Locale.getDefault(),
    ): List<Pair<String, BigDecimal>> {
        val formatter = SimpleDateFormat("MMM yy", locale)
        val calendar = Calendar.getInstance().apply { time = now }
        val buckets = LinkedHashMap<String, BigDecimal>()
        val labels = mutableMapOf<String, String>()
        for (index in 0 until months) {
            val key = "${calendar.get(Calendar.YEAR)}-${calendar.get(Calendar.MONTH)}"
            labels[key] = formatter.format(calendar.time)
            buckets[key] = BigDecimal.ZERO
            calendar.add(Calendar.MONTH, -1)
        }
        rows.forEach { transaction ->
            val rowCalendar = Calendar.getInstance().apply { time = transaction.date }
            val key = "${rowCalendar.get(Calendar.YEAR)}-${rowCalendar.get(Calendar.MONTH)}"
            if (key in buckets) {
                buckets[key] = buckets.getValue(key) + effectFor(transaction, accountId, defaultAccountId)
            }
        }
        return buckets.entries.map { (key, net) -> labels.getValue(key) to net }
    }
}
