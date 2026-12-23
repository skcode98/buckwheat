package com.danilkinkin.buckwheat.di

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

// INCOME rows are saved like any other row but never move the budget counters.
class SpendsRepositoryIncomeTest : SpendsRepositoryTestBase() {

    @Test
    fun addIncomeDoesNotMoveBudgetCounters() = runTest {
        setBudget()
        val spentBefore = spendsRepository.getSpentFromDailyBudget().first()
        val dailyBudgetBefore = spendsRepository.getDailyBudget().first()

        val income = Transaction(
            type = TransactionType.INCOME,
            value = 50.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(income)

        assertNotEquals(0, income.uid)
        assert(spendsRepository.getAllTransactions().first().any { it.uid == income.uid })
        assertEquals(spentBefore, spendsRepository.getSpentFromDailyBudget().first())
        assertEquals(dailyBudgetBefore, spendsRepository.getDailyBudget().first())
    }

    @Test
    fun removeIncomeDoesNotMoveBudgetCounters() = runTest {
        setBudget()
        val income = Transaction(
            type = TransactionType.INCOME,
            value = 50.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(income)
        val spentBefore = spendsRepository.getSpentFromDailyBudget().first()

        spendsRepository.removeSpent(income)

        assertEquals(spentBefore, spendsRepository.getSpentFromDailyBudget().first())
    }

    @Test
    fun editIncomeDoesNotMoveBudgetCounters() = runTest {
        setBudget()
        val income = Transaction(
            type = TransactionType.INCOME,
            value = 50.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(income)
        val spentBefore = spendsRepository.getSpentFromDailyBudget().first()

        spendsRepository.editSpent(income, income.copy(value = 80.toBigDecimal()))

        assertEquals(spentBefore, spendsRepository.getSpentFromDailyBudget().first())
    }

    @Test
    fun editIncomeToSpentMovesCountersByNewValueOnly() = runTest {
        setBudget()
        val income = Transaction(
            type = TransactionType.INCOME,
            value = 50.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(income)
        val spentBefore = spendsRepository.getSpentFromDailyBudget().first()

        spendsRepository.editSpent(
            income,
            income.copy(type = TransactionType.SPENT, value = 30.toBigDecimal()),
        )

        assertEquals(
            spentBefore + 30.toBigDecimal().setScale(2),
            spendsRepository.getSpentFromDailyBudget().first(),
        )
    }
}
