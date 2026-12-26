package com.danilkinkin.buckwheat.accounts

import androidx.compose.ui.graphics.Color
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType

// Deterministic per-account identity: a stable color (by account id unless the user
// picked one) and an icon (per account type unless the user picked one), used in the
// editor chips, wallet switcher and history rows so accounts are recognizable at a
// glance when multi-account is on.
object AccountColors {

    private val palette = listOf(
        Color(0xFF4F7CAC),
        Color(0xFFE07A5F),
        Color(0xFF81B29A),
        Color(0xFFD9A441),
        Color(0xFF9B7EBD),
        Color(0xFF5FB4AE),
    )

    // Curated icon set for the account picker (name -> drawable). "receipt" and
    // "directions" reuse existing vectors; no new dependency.
    private val iconSet = linkedMapOf(
        "money" to R.drawable.ic_money,
        "currency" to R.drawable.ic_currency,
        "wallet" to R.drawable.ic_balance_wallet,
        "label" to R.drawable.ic_label,
        "receipt" to R.drawable.ic_receipt,
        "directions" to R.drawable.ic_directions,
    )

    val paletteSize: Int get() = palette.size
    val iconNames: List<String> get() = iconSet.keys.toList()

    fun colorAt(index: Int): Color =
        palette[((index % palette.size) + palette.size) % palette.size]

    fun colorForId(accountId: Long?): Color {
        if (accountId == null) return palette[0]
        val index = ((accountId % palette.size) + palette.size) % palette.size
        return palette[index.toInt()]
    }

    // User-chosen color wins; otherwise the historical id-derived color.
    fun colorForAccount(account: Account): Color =
        if (account.color >= 0) colorAt(account.color) else colorForId(account.id)

    fun iconForType(type: AccountType): Int = when (type) {
        AccountType.CASH -> R.drawable.ic_money
        AccountType.BANK -> R.drawable.ic_payment_bank
        AccountType.CARD -> R.drawable.ic_payment_card
        AccountType.WALLET -> R.drawable.ic_balance_wallet
        AccountType.OTHER -> R.drawable.ic_label
    }

    fun iconAt(name: String): Int? = iconSet[name]

    // User-chosen icon wins; otherwise the one derived from the account type.
    fun iconForAccount(account: Account): Int =
        iconSet[account.icon] ?: if (account.type == AccountType.WALLET && account.defaultMethod == "LITE") {
            R.drawable.ic_payment_mobile
        } else {
            iconForType(account.type)
        }
}
