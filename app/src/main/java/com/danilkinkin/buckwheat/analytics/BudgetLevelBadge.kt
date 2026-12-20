package com.danilkinkin.buckwheat.analytics

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.budget.BudgetLevel

// Compact 80%/100% marker shared by the budget cards and past-period rows.
@Composable
fun BudgetLevelBadge(
    level: BudgetLevel,
    modifier: Modifier = Modifier,
) {
    when (level) {
        BudgetLevel.OK -> Unit

        BudgetLevel.WARNING -> BudgetStatusBadge(
            text = stringResource(R.string.budget_level_warning),
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = modifier,
        )

        BudgetLevel.OVER -> BudgetStatusBadge(
            text = stringResource(R.string.budget_level_over),
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            modifier = modifier,
        )
    }
}

@Composable
fun BudgetStatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

// Shown when the active budget was saved in a different currency. Amounts are never
// converted automatically; the optional action re-opens the constructor for an explicit
// re-apply in the current currency.
@Composable
fun BudgetPausedBanner(
    budgetCurrency: String,
    currentCurrency: String,
    modifier: Modifier = Modifier,
    onReapply: (() -> Unit)? = null,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.budget_paused_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(
                    R.string.budget_paused_description,
                    budgetCurrency,
                    currentCurrency.ifBlank { "-" },
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            onReapply?.let { action ->
                TextButton(onClick = action) {
                    Text(stringResource(R.string.budget_reapply, budgetCurrency))
                }
            }
        }
    }
}
