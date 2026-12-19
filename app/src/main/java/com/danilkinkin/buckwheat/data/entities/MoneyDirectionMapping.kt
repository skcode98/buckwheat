package com.danilkinkin.buckwheat.data.entities

import com.danilkinkin.buckwheat.parser.MoneyDirection

/**
 * Bridge between the pure-JVM `:parser` direction enum and the app's stored [TransactionType].
 * `:parser` must not depend on `:app`, so the mapping lives here at the boundary.
 */
fun MoneyDirection.toTransactionType(): TransactionType = when (this) {
    MoneyDirection.SPENT -> TransactionType.SPENT
    MoneyDirection.INCOME -> TransactionType.INCOME
}
