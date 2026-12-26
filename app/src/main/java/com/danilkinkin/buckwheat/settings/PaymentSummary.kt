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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.accounts.PaymentGroup
import com.danilkinkin.buckwheat.accounts.PaymentMethod
import com.danilkinkin.buckwheat.ui.featureCardColors
import com.danilkinkin.buckwheat.ui.featureCardShape

@Composable
internal fun methodLabel(key: String?): String {
    val label = stringResource(PaymentMethod.from(key).label)
    return if (key?.startsWith("DEBIT:") == true)
        stringResource(R.string.method_named, label, key.substringAfter(':')) else label
}

@Composable
internal fun PaymentSummary(groups: List<PaymentGroup>, onAccount: (Long) -> Unit) {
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
                PaymentSection(PaymentGroup(stringResource(method.label), currency, lines), onAccount)
            }
        } else {
            accounts.forEach { group -> PaymentSection(group, onAccount) }
        }
    }
}

@Composable
private fun PaymentSection(group: PaymentGroup, onAccount: (Long) -> Unit) {
    var expanded by rememberSaveable(group.name, group.currency) { mutableStateOf(false) }
    Card(colors = featureCardColors(), shape = featureCardShape,
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(group.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Text(paymentAmount(group.total, group.currency), style = MaterialTheme.typography.titleMedium)
            Icon(painterResource(R.drawable.ic_arrow_right), null,
                Modifier.padding(start = 8.dp).size(18.dp).rotate(if (expanded) 90f else 0f))
        }
        if (expanded) group.lines.forEach { line ->
            Row(Modifier.fillMaxWidth().clickable { onAccount(line.account.id) }
                .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(methodLabel(line.key), style = MaterialTheme.typography.bodyMedium)
                    Text(line.account.name, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(paymentAmount(line.amount, group.currency), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
