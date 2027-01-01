package com.danilkinkin.buckwheat.recalcBudget

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.DescriptionButton
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.util.getAnnotatedString
import com.danilkinkin.buckwheat.util.numberFormat
import java.math.BigDecimal

@Composable
fun AddToTodayButton(
    recalcBudgetViewModel: RecalcBudgetViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    appViewModel: AppViewModel = hiltViewModel(),
    onSet: () -> Unit = {},
) {
    val context = LocalContext.current

    val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
    val nextDayBudget by recalcBudgetViewModel.nextDayBudget.collectAsState()
    val budgetPerDayAdd by recalcBudgetViewModel.newDailyBudgetIfAddToday.collectAsState()


    DescriptionButton(
        title = { Text(stringResource(R.string.add_current_day_title), style = MaterialTheme.typography.titleLarge) },
        description = {

            val budgetTodayStr = numberFormat(
                context,
                budgetPerDayAdd,
                currency = currency,
            )
            val nextDaysBudgetStr = numberFormat(
                context,
                nextDayBudget,
                currency = currency,
            )
            val resultStr = stringResource(
                R.string.add_current_day_description,
                budgetTodayStr,
                nextDaysBudgetStr,
            )

            Text(
                getAnnotatedString(
                    resultStr,
                    listOf(
                        Pair(
                            resultStr.indexOf(budgetTodayStr),
                            resultStr.indexOf(budgetTodayStr) + budgetTodayStr.length,
                        ),
                        Pair(
                            resultStr.indexOf(nextDaysBudgetStr),
                            resultStr.indexOf(nextDaysBudgetStr) + nextDaysBudgetStr.length,
                        ),
                    ),
                    listOf(
                        SpanStyle(fontWeight = FontWeight.W900),
                        SpanStyle(fontWeight = FontWeight.W900),
                    ),
                )
            )
        },
        onClick = {
            spendsViewModel.setDailyBudget(budgetPerDayAdd)

            onSet()
        },
    )
}