package com.danilkinkin.buckwheat.wealth.networth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.ui.featureCardShape
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

@Composable
fun NetWorthPanel(
    modifier: Modifier = Modifier,
    viewModel: NetWorthViewModel = hiltViewModel(),
) {
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refresh() }
    val s = snapshot ?: return

    val money = { v: java.math.BigDecimal ->
        NumberFormat.getCurrencyInstance(Locale.getDefault()).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }.format(v.setScale(2, RoundingMode.HALF_UP))
    }

    Surface(
        modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
        shape = featureCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.net_worth_title), style = MaterialTheme.typography.titleMedium)
            Text(money(s.netWorth), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.net_worth_assets), style = MaterialTheme.typography.bodyMedium)
                Text(money(s.gross), style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.net_worth_debts_net), style = MaterialTheme.typography.bodyMedium)
                Text(money(s.netDebts), style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                stringResource(R.string.net_worth_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
