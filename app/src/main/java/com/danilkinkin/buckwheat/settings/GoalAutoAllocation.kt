package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.data.entities.SavingsGoal
import java.math.BigDecimal

// Leftover daily budget = the part of today's allowance that has not been spent yet.
// Never negative: an overspent day leaves nothing to auto-allocate.
internal fun dailyLeftover(
    dailyBudget: BigDecimal,
    spentFromDailyBudget: BigDecimal,
): BigDecimal = (dailyBudget - spentFromDailyBudget).coerceAtLeast(BigDecimal.ZERO)

// The goal that should receive automatically moved leftover money: the incomplete
// goal with the nearest target date. Goals without a deadline sort last; ties keep
// list order.
internal fun nearestGoal(goals: List<SavingsGoal>): SavingsGoal? =
    goals.asSequence()
        .filter { !it.completed && it.targetAmount > it.currentAmount }
        .minByOrNull { it.deadline?.time ?: Long.MAX_VALUE }
