package com.danilkinkin.buckwheat.accounts

import androidx.compose.ui.graphics.Color
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.entities.AccountType

// Deterministic per-account identity: a stable color (by account id) and an icon per
// account type, used in the editor chips, wallet switcher and history rows so accounts
// are recognizable at a glance when multi-account is on.
object AccountColors {

    private val palette = listOf(
        Color(0xFF4F7CAC),
        Color(0xFFE07A5F),
        Color(0xFF81B29A),
        Color(0xFFD9A441),
        Color(0xFF9B7EBD),
        Color(0xFF5FB4AE),
    )

    fun colorForId(accountId: Long?): Color {
        if (accountId == null) return palette[0]
        val index = ((accountId % palette.size) + palette.size) % palette.size
        return palette[index.toInt()]
    }

    fun iconForType(type: AccountType): Int = when (type) {
        AccountType.CASH -> R.drawable.ic_money
        AccountType.BANK -> R.drawable.ic_currency
        AccountType.CARD -> R.drawable.ic_currency
        AccountType.WALLET -> R.drawable.ic_balance_wallet
        AccountType.OTHER -> R.drawable.ic_label
    }
}
