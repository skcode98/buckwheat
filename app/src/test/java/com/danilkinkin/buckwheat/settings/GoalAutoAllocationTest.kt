package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.data.entities.SavingsGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class GoalAutoAllocationTest {
    @Test
    fun leftoverIsUnspentPartOfTodayAllowance() {
        assertEquals(
            0,
            dailyLeftover(BigDecimal("100.00"), BigDecimal("40.00")).compareTo(BigDecimal("60.00")),
        )
    }

    @Test
    fun leftoverIsZeroWhenAllowanceFullySpent() {
        assertEquals(
            0,
            dailyLeftover(BigDecimal("100.00"), BigDecimal("100.00")).compareTo(BigDecimal.ZERO),
        )
    }

    @Test
    fun leftoverIsZeroWhenOverspent() {
        assertEquals(
            0,
            dailyLeftover(BigDecimal("100.00"), BigDecimal("130.00")).compareTo(BigDecimal.ZERO),
        )
    }

    @Test
    fun leftoverIsZeroWhenNothingWasBudgeted() {
        assertEquals(
            0,
            dailyLeftover(BigDecimal.ZERO, BigDecimal.ZERO).compareTo(BigDecimal.ZERO),
        )
    }

    private fun goal(
        id: Long,
        days: Long?,
        completed: Boolean = false,
        current: String = "0",
    ) = SavingsGoal(
        name = "goal-$id",
        targetAmount = BigDecimal("1000"),
        currentAmount = BigDecimal(current),
        deadline = days?.let { Date(System.currentTimeMillis() + it * 86_400_000L) },
        completed = completed,
        id = id,
    )

    @Test
    fun nearestGoalPicksClosestDeadline() {
        val result = nearestGoal(listOf(goal(1, 10), goal(2, 2), goal(3, 5)))

        assertEquals(2L, result?.id)
    }

    @Test
    fun nearestGoalSkipsCompletedAndReachedGoals() {
        val result = nearestGoal(
            listOf(
                goal(1, 1, completed = true),
                goal(2, 2, current = "1000"),
                goal(3, 5),
            ),
        )

        assertEquals(3L, result?.id)
    }

    @Test
    fun nearestGoalSortsUndatedGoalsLast() {
        val result = nearestGoal(listOf(goal(1, null), goal(2, 30)))

        assertEquals(2L, result?.id)
    }

    @Test
    fun nearestGoalNullWhenNothingEligible() {
        assertNull(nearestGoal(emptyList()))
        assertNull(nearestGoal(listOf(goal(1, 1, completed = true))))
    }
}
