package com.danilkinkin.buckwheat.parser

/**
 * Direction of a parsed money movement, independent of the app's storage model.
 *
 * `:parser` is a pure JVM module and must not depend on `:app` entities. The app maps this
 * onto its own `TransactionType` at the boundary (see MoneyDirectionMapping in `:app`).
 */
enum class MoneyDirection {
    SPENT,
    INCOME,
}
