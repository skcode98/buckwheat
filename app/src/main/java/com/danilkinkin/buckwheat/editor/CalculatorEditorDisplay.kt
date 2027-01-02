package com.danilkinkin.buckwheat.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.keyboard.AmountExpression
import com.danilkinkin.buckwheat.keyboard.AmountExpressionResult
import com.danilkinkin.buckwheat.keyboard.messageRes

@Composable
fun CalculatorEditorDisplay(
    expression: String,
    maxFractionDigits: Int,
    decimalDivider: Char,
    modifier: Modifier = Modifier,
) {
    val result = remember(expression, maxFractionDigits, decimalDivider) {
        if (expression.isEmpty()) {
            null
        } else {
            AmountExpression.evaluate(expression, maxFractionDigits, decimalDivider)
        }
    }
    val resultLabel = stringResource(R.string.editor_calc_result)

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().padding(horizontal = 28.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        val compact = maxHeight < 96.dp
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = expression.ifEmpty { "0" },
                style = (if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall)
                    .copy(fontFeatureSettings = "tnum"),
                color = if (expression.isEmpty()) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            when (result) {
                is AmountExpressionResult.Success -> {
                    Spacer(Modifier.height(if (compact) 0.dp else 2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "=",
                            style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                        Text(
                            text = result.value.stripTrailingZeros().toPlainString(),
                            style = (if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge)
                                .copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .semantics { contentDescription = resultLabel },
                        )
                    }
                }

                is AmountExpressionResult.Failure -> {
                    Text(
                        text = stringResource(result.reason.messageRes()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                null -> Unit
            }
        }
    }
}
