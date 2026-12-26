package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.accounts.PaymentGroup
import com.danilkinkin.buckwheat.accounts.PaymentMethod
import com.danilkinkin.buckwheat.accounts.AccountColors
import com.danilkinkin.buckwheat.ui.RowIcon
import com.danilkinkin.buckwheat.ui.featureCardColors
import com.danilkinkin.buckwheat.ui.featureCardShape

@Composable
internal fun methodLabel(key: String?): String {
    val label = stringResource(PaymentMethod.from(key).label)
    return if (key?.startsWith("DEBIT:") == true)
        stringResource(R.string.method_named, label, key.substringAfter(':')) else label
}

@Composable
internal fun PaymentSummary(groups: List<PaymentGroup>, onAccount: (Long, String) -> Unit) {
    var byMethod by rememberSaveable { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!byMethod, { byMethod = false }, { Text(stringResource(R.string.method_by_account)) })
        FilterChip(byMethod, { byMethod = true }, { Text(stringResource(R.string.method_by_method)) })
    }
    groups.groupBy { it.currency }.forEach { (currency, accounts) ->
        Text(stringResource(R.string.method_total), style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
        Text(paymentAmount(accounts.sumOf { it.total }, currency),
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        if (byMethod) {
            accounts.flatMap { it.lines }.groupBy { it.method }.forEach { (method, lines) ->
                PaymentSection(PaymentGroup(stringResource(method.label), currency, lines), true, onAccount)
            }
        } else {
            accounts.forEach { group -> PaymentSection(group, false, onAccount) }
        }
    }
}

@Composable
private fun PaymentSection(group: PaymentGroup, byMethod: Boolean, onAccount: (Long, String) -> Unit) {
    var expanded by rememberSaveable(group.name, group.currency) { mutableStateOf(false) }
    val sectionState = stringResource(if (expanded) R.string.settings_expanded else R.string.settings_collapsed)
    Card(colors = featureCardColors(), shape = featureCardShape,
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(Modifier.fillMaxWidth().semantics { stateDescription = sectionState }
            .clickable { expanded = !expanded }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val first = group.lines.first()
            if (byMethod) RowIcon(painterResource(routeIcon(first.method)))
            else com.danilkinkin.buckwheat.accounts.BankMark(group.name, first.account)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(group.name, style = MaterialTheme.typography.titleSmall)
                Text(paymentAmount(group.total, group.currency), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
            }
            Icon(painterResource(R.drawable.ic_arrow_right), null,
                Modifier.padding(start = 8.dp).size(18.dp).rotate(if (expanded) 90f else 0f))
        }
        if (expanded) group.lines.forEach { line ->
            Row(Modifier.fillMaxWidth().clickable { onAccount(line.account.id, line.key.orEmpty()) }
                .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(routeIcon(PaymentMethod.from(line.key))), null,
                    Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(methodLabel(line.key), style = MaterialTheme.typography.bodyMedium)
                    Text(line.account.name, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(paymentAmount(line.amount, group.currency), style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

internal fun routeIcon(method: PaymentMethod): Int = when (method) {
    PaymentMethod.CREDIT, PaymentMethod.DEBIT -> R.drawable.ic_payment_card
    PaymentMethod.UPI, PaymentMethod.RUPAY_UPI -> R.drawable.ic_payment_mobile
    PaymentMethod.DIRECT -> R.drawable.ic_payment_bank
    PaymentMethod.CASH -> R.drawable.ic_money
    PaymentMethod.WALLET -> R.drawable.ic_balance_wallet
    PaymentMethod.LITE -> R.drawable.ic_payment_mobile
    PaymentMethod.UNSPECIFIED -> R.drawable.ic_label
}
