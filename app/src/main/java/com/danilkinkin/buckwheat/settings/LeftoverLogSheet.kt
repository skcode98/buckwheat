package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Locale

const val LEFTOVER_LOG_SHEET = "leftoverLog"

// Per-day leftover budget log for the current period: each past day (and today)
// logs max(0, daily budget - spent), so overspent days log zero, not a negative.
@Composable
fun LeftoverLogSheet(
    onClose: () -> Unit,
    viewModel: SpendsViewModel = hiltViewModel(),
) {
    val dailyBudget by viewModel.dailyBudget.collectAsStateWithLifecycle()
    // Budget-scoped: leftover is what the plan's daily allowance has left.
    val spends by viewModel.periodBudgetSpends.collectAsStateWithLifecycle()
    val startDate by viewModel.startPeriodDate.collectAsStateWithLifecycle()
    val log = remember(dailyBudget, spends, startDate) {
        buildLeftoverLog(dailyBudget, spends, startDate)
    }
    val dayFormat = remember { SimpleDateFormat("d MMM yyyy", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = LocalBottomSheetScrollState.current.topPadding),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 8.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.leftover_log_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.bill_close))
            }
        }
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            shape = MaterialTheme.shapes.extraLarge,
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.leftover_log_total),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(log.total.money(), style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = stringResource(R.string.leftover_log_days, log.days.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        if (log.days.isEmpty()) {
            EmptyState(
                icon = painterResource(R.drawable.ic_receipt),
                description = stringResource(R.string.leftover_log_empty),
            )
        } else {
            log.days.asReversed().forEach { day ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(dayFormat.format(day.date), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = stringResource(R.string.leftover_log_spent, day.spent.money()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(day.leftover.money(), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun BigDecimal.money(): String = setScale(2, RoundingMode.HALF_UP).toPlainString()
