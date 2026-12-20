package com.danilkinkin.buckwheat.di

import android.content.Context
import android.util.Log
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.data.budget.daysLeftInclusive
import com.danilkinkin.buckwheat.util.toLocalDate
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.lang.Long.min
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BudgetCalculator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val getCurrentDateUseCase: GetCurrentDateUseCase,
) {
    private fun getBudget() = context.budgetDataStore.data.map {
        (it[budgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO).setScale(2, RoundingMode.HALF_EVEN)
    }

    private fun getSpent() = context.budgetDataStore.data.map {
        (it[spentStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO).setScale(2, RoundingMode.HALF_EVEN)
    }

    private fun getDailyBudget() = context.budgetDataStore.data.map {
        (it[dailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO).setScale(2, RoundingMode.HALF_EVEN)
    }

    private fun getSpentFromDailyBudget() = context.budgetDataStore.data.map {
        (it[spentFromDailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO).setScale(2, RoundingMode.HALF_EVEN)
    }

    private fun getFinishPeriodDate() = context.budgetDataStore.data.map {
        it[finishPeriodDateStoreKey]?.let { value -> Date(value) }
    }

    private fun getStartPeriodDate() = context.budgetDataStore.data.map {
        it[startPeriodDateStoreKey]?.let { value -> Date(value) }
    }

    private fun getLastChangeDailyBudgetDate() = context.budgetDataStore.data.map {
        it[lastChangeDailyBudgetDateStoreKey]?.let { value -> Date(value) }
    }

    // Inclusive calendar days left, DST-safe (the old countDays derived days from epoch
    // millis and could shave one across a 23-hour DST day).
    private fun daysLeft(finish: Date): Long =
        daysLeftInclusive(getCurrentDateUseCase().toLocalDate(), finish.toLocalDate())

    suspend fun whatBudgetForDay(
        excludeCurrentDay: Boolean = false,
        applyTodaySpends: Boolean = false,
        notCommittedSpent: BigDecimal = BigDecimal.ZERO
    ): BigDecimal {
        val budget = getBudget().first()
        val spent = getSpent().first()
        val dailyBudget = getDailyBudget().first()
        val spentFromDailyBudget = getSpentFromDailyBudget().first()
        val finishPeriodDate =
            getFinishPeriodDate().first() ?: return BigDecimal.ZERO

        val restDays =
            daysLeft(finishPeriodDate) - if (excludeCurrentDay) 1 else 0
        var restBudget = budget - spent

        restBudget -= notCommittedSpent

        if (applyTodaySpends) {
            restBudget -= spentFromDailyBudget
        } else if (excludeCurrentDay) {
            restBudget -= dailyBudget
        }

        val whatBudgetForDay = restBudget
            .divide(
                restDays.toBigDecimal().coerceAtLeast(BigDecimal(1)),
                2,
                RoundingMode.HALF_EVEN
            )

        Log.d(
            "BudgetCalculator",
            "Check what budget for day ["
                    + "date: ${getCurrentDateUseCase()} "
                    + "what budget for day: $whatBudgetForDay "
                    + "excludeCurrentDay: $excludeCurrentDay "
                    + "applyTodaySpends: $applyTodaySpends "
                    + "notCommittedSpent: $notCommittedSpent "
                    + "budget: $budget "
                    + "spent: $spent "
                    + "daily budget: $dailyBudget "
                    + "spent from daily budget: $spentFromDailyBudget "
                    + "rest budget: $restBudget "
                    + "rest days: $restDays"
                    + "]"
        )

        return whatBudgetForDay
    }

    suspend fun howMuchBudgetRest(): BigDecimal {
        val budget = getBudget().first()
        val spent = getSpent().first()
        val spentFromDailyBudget = getSpentFromDailyBudget().first()

        return budget - spent - spentFromDailyBudget
    }

    suspend fun howMuchNotSpent(
        excludeSkippedPart: Boolean = false,
    ): BigDecimal {
        val budget = getBudget().first()
        val spent = getSpent().first()
        val dailyBudget = getDailyBudget().first()
        val spentFromDailyBudget = getSpentFromDailyBudget().first()
        val finishPeriodDate =
            getFinishPeriodDate().first() ?: return BigDecimal.ZERO
        val lastChangeDailyBudgetDate =
            getLastChangeDailyBudgetDate().first() ?: getStartPeriodDate().first() ?: getCurrentDateUseCase()


        val restDays = daysLeft(finishPeriodDate).coerceAtLeast(0)
        val skippedDays = daysLeftInclusive(
            lastChangeDailyBudgetDate.toLocalDate(),
            Date(min(getCurrentDateUseCase().time, finishPeriodDate.time)).toLocalDate(),
        ).coerceAtLeast(0) - 1

        var restBudget = budget - spent

        // Cap skippedDays at restDays to prevent negative "not spent" when skippedDays > restDays
        val effectiveSkippedDays = minOf(skippedDays, restDays)

        val howMuchNotSpent = if (restDays == 0L) {
            restBudget - spentFromDailyBudget
        } else if (excludeSkippedPart) {
            restBudget
                .minus(dailyBudget * effectiveSkippedDays.toBigDecimal())
                .divide(
                    (restDays).coerceAtLeast(1).toBigDecimal(),
                    2,
                    RoundingMode.HALF_EVEN,
                )
                .multiply((effectiveSkippedDays).coerceAtLeast(0).toBigDecimal())
                .plus(dailyBudget - spentFromDailyBudget)
        } else {
            restBudget
                .minus(dailyBudget)
                .divide(
                    (restDays + effectiveSkippedDays - 1).coerceAtLeast(1).toBigDecimal(),
                    2,
                    RoundingMode.HALF_EVEN,
                )
                .multiply((effectiveSkippedDays).coerceAtLeast(0).toBigDecimal())
                .plus(dailyBudget - spentFromDailyBudget)
        }

        Log.d(
            "BudgetCalculator",
            "How much not spent check ["
                    + "how much not spent: $howMuchNotSpent "
                    + "rest budget: $restBudget "
                    + "restDays: $restDays "
                    + "skippedDays: $skippedDays "
                    + "effectiveSkippedDays: $effectiveSkippedDays "
                    + "lastChangeDailyBudgetDate: $lastChangeDailyBudgetDate "
                    + "getCurrentDateUseCase: ${getCurrentDateUseCase()} "
                    + "dailyBudget: $dailyBudget "
                    + "spentFromDailyBudget: $spentFromDailyBudget "
                    + "]"
        )

        return howMuchNotSpent
    }

    suspend fun nextDayBudget(
        excludeSkippedPart: Boolean = false,
    ): BigDecimal {
        val budget = getBudget().first()
        val spent = getSpent().first()
        val dailyBudget = getDailyBudget().first()
        val spentFromDailyBudget = getSpentFromDailyBudget().first()
        val finishPeriodDate =
            getFinishPeriodDate().first() ?: return BigDecimal.ZERO
        val lastChangeDailyBudgetDate =
            getLastChangeDailyBudgetDate().first() ?: getStartPeriodDate().first() ?: getCurrentDateUseCase()


        val restDays = daysLeft(finishPeriodDate).coerceAtLeast(0)
        val skippedDays = daysLeftInclusive(
            lastChangeDailyBudgetDate.toLocalDate(),
            Date(min(getCurrentDateUseCase().time, finishPeriodDate.time)).toLocalDate(),
        ).coerceAtLeast(0) - 1

        var restBudget = budget - spent

        // Cap skippedDays at restDays to prevent negative daily budget when skippedDays > restDays
        val effectiveSkippedDays = minOf(skippedDays, restDays)

        val nextDailyBudget = if (restDays == 0L) {
            restBudget - spentFromDailyBudget
        } else if (excludeSkippedPart) {
            restBudget
                .minus(dailyBudget * effectiveSkippedDays.toBigDecimal())
                .divide(
                    (restDays).coerceAtLeast(1).toBigDecimal(),
                    2,
                    RoundingMode.HALF_EVEN,
                )
        } else {
            restBudget
                .minus(dailyBudget)
                .divide(
                    (restDays + effectiveSkippedDays - 1).coerceAtLeast(1).toBigDecimal(),
                    2,
                    RoundingMode.HALF_EVEN,
                )
        }

        Log.d(
            "BudgetCalculator",
            "Next day budget ["
                    + "next daily budget: $nextDailyBudget "
                    + "rest budget: $restBudget "
                    + "restDays: $restDays "
                    + "skippedDays: $skippedDays "
                    + "effectiveSkippedDays: $effectiveSkippedDays "
                    + "lastChangeDailyBudgetDate: $lastChangeDailyBudgetDate "
                    + "getCurrentDateUseCase: ${getCurrentDateUseCase()} "
                    + "dailyBudget: $dailyBudget "
                    + "spent from daily budget: $spentFromDailyBudget "
                    + "]"
        )

        return nextDailyBudget
    }

    suspend fun howMuchSaved(): BigDecimal {
        val budget = getBudget().first()
        val spent = getSpent().first()
        val dailyBudget = getDailyBudget().first()
        val spentFromDailyBudget = getSpentFromDailyBudget().first()
        val finishPeriodDate =
            getFinishPeriodDate().first() ?: return BigDecimal.ZERO
        val lastChangeDailyBudgetDate =
            getLastChangeDailyBudgetDate().first() ?: getStartPeriodDate().first() ?: getCurrentDateUseCase() ?: getCurrentDateUseCase()


        val restDays = daysLeft(finishPeriodDate).coerceAtLeast(0)
        val skippedDays = daysLeftInclusive(
            lastChangeDailyBudgetDate.toLocalDate(),
            Date(min(getCurrentDateUseCase().time, finishPeriodDate.time)).toLocalDate(),
        ).coerceAtLeast(0) - 1
        val restBudget = budget - spent

        // Cap skippedDays at restDays to prevent negative saved when skippedDays > restDays
        val effectiveSkippedDays = minOf(skippedDays, restDays)

        val howMuchSaved = if (restDays == 0L) {
            restBudget - spentFromDailyBudget
        } else {
            restBudget
                .minus(dailyBudget)
                .divide(
                    (restDays + effectiveSkippedDays - 1).coerceAtLeast(1).toBigDecimal(),
                    2,
                    RoundingMode.HALF_EVEN,
                )
                .multiply((effectiveSkippedDays - 1).coerceAtLeast(0).toBigDecimal())
                .plus(dailyBudget - spentFromDailyBudget)
        }

        Log.d(
            "BudgetCalculator",
            "How much saved check ["
                    + "how much saved: $howMuchSaved "
                    + "rest budget: $restBudget "
                    + "restDays: $restDays "
                    + "skippedDays: $skippedDays "
                    + "effectiveSkippedDays: $effectiveSkippedDays "
                    + "lastChangeDailyBudgetDate: $lastChangeDailyBudgetDate "
                    + "getCurrentDateUseCase: ${getCurrentDateUseCase()} "
                    + "dailyBudget: $dailyBudget "
                    + "spent from daily budget: $spentFromDailyBudget "
                    + "]"
        )

        return howMuchSaved
    }
}
