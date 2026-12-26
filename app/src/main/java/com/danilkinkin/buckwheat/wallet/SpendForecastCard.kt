package com.danilkinkin.buckwheat.wallet

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.prettyDate
import java.util.Date
import com.danilkinkin.buckwheat.ui.featureCardColors
import com.danilkinkin.buckwheat.ui.featureCardShape

@Composable
fun SpendForecastCard(
    forecast: SpendForecast,
    currency: ExtendCurrency,
    finishDate: Date,
    budget: java.math.BigDecimal,
) {
    val context = LocalContext.current
    val remaining = (budget - forecast.projectedTotal).setScale(2, java.math.RoundingMode.HALF_UP)
    val over = remaining.signum() < 0

    Card(
        shape = featureCardShape,
        modifier = Modifier.fillMaxWidth(),
        colors = featureCardColors(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_equalizer),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    stringResource(
                        if (over) R.string.forecast_over else R.string.forecast_left,
                        numberFormat(context, remaining.abs(), currency, exact = true),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(
                        R.string.forecast_projected,
                        forecast.projectedPercent.setScale(0, java.math.RoundingMode.HALF_UP)
                            .coerceAtMost(java.math.BigDecimal.valueOf(Int.MAX_VALUE.toLong())).toInt(),
                        numberFormat(context, forecast.projectedTotal, currency),
                        prettyDate(finishDate, pattern = "dd MMM"),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
