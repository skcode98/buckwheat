package com.danilkinkin.buckwheat.accounts

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.ui.RowIcon

@Composable
internal fun BankMark(name: String, account: Account) {
    val tokens = name.uppercase().split(Regex("[^A-Z]+"))
    val mark = when {
        account.type != AccountType.BANK && account.type != AccountType.CARD -> null
        "SBI" in tokens || name.contains("State Bank of India", ignoreCase = true) -> R.drawable.ic_bank_sbi
        "HDFC" in tokens -> R.drawable.ic_bank_hdfc
        "AXIS" in tokens -> R.drawable.ic_bank_axis
        "ICICI" in tokens -> R.drawable.ic_bank_icici
        else -> null
    }
    if (mark == null) RowIcon(painterResource(AccountColors.iconForAccount(account)))
    else Image(painterResource(mark), null, Modifier.size(30.dp))
}
