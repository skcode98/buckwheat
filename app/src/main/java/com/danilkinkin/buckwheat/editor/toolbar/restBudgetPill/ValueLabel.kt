package com.danilkinkin.buckwheat.editor.toolbar.restBudgetPill

import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.base.AnimatedNumber
import com.danilkinkin.buckwheat.util.HarmonizedColorPalette

@Composable
fun ValueLabel(
    harmonizedColor: HarmonizedColorPalette,
    restBudgetPillViewModel: RestBudgetPillViewModel = hiltViewModel(),
) {
    val budgetState by restBudgetPillViewModel.state.collectAsStateWithLifecycle()
    val todayBudget by restBudgetPillViewModel.todayBudget.collectAsStateWithLifecycle()
    val newDailyBudget by restBudgetPillViewModel.newDailyBudget.collectAsStateWithLifecycle()

    AnimatedContent(
        label = "Budget animated content",
        targetState = budgetState
    ) { targetState ->
        when (targetState) {
            DaileBudgetState.NORMAL -> {
                AnimatedNumber(
                    value = NumberDisplayConfig.displayAmount(todayBudget),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
            }
            DaileBudgetState.BUDGET_END, DaileBudgetState.NOT_SET -> {}
            DaileBudgetState.OVERDRAFT -> {
                AnimatedNumber(
                    value = NumberDisplayConfig.displayAmount(newDailyBudget),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
            }
        }
    }
    Spacer(modifier = Modifier.width(20.dp))
}