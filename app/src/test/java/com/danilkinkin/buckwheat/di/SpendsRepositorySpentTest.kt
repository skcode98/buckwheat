package com.danilkinkin.buckwheat.di

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class SpendsRepositorySpentTest : SpendsRepositoryTestBase() {

    // Check spent in same day added correctly
    @Test
    fun addSpentTest() = runTest {
        setBudget()

        val spend = Transaction(TransactionType.SPENT, 10.toBigDecimal(), currentDateUseCase.value)
        spendsRepository.addSpent(spend)

        assert(spendsRepository.getAllSpends().first().contains(spend))
        assert(spendsRepository.getSpentFromDailyBudget().first() == 10.toBigDecimal().setScale(2))
    }

    // Check spent in previous day added correctly
    @Test
    fun addSpentInPreviousDayTest() = runTest {
        setBudget()

        val spend = Transaction(TransactionType.SPENT, 10.toBigDecimal(), currentDateUseCase.value)

        rewindTime(1)
        distributeBudget()

        spendsRepository.addSpent(spend)

        assert(spendsRepository.getSpentFromDailyBudget().first() == 0.toBigDecimal().setScale(2)) {
            "previous-day spend leaked into today's counter: spentFromDailyBudget=${spendsRepository.getSpentFromDailyBudget().first()} spent=${spendsRepository.getSpent().first()} now=${currentDateUseCase.value}"
        }
        assert(spendsRepository.nextDayBudget() == 110.toBigDecimal().setScale(2))
        assert(spendsRepository.getSpent().first() == 10.toBigDecimal().setScale(2))
    }

    // Check today spent removed correctly
    @Test
    fun removeSpendTest() = runTest {
        setBudget()

        val spend_1 = Transaction(
            type = TransactionType.SPENT,
            value = 10.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        val spend_2 = Transaction(
            type = TransactionType.SPENT,
            value = 20.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(spend_1)
        spendsRepository.addSpent(spend_2)
        spendsRepository.removeSpent(spend_1)
        val spends = spendsRepository.getAllSpends().first().filter { it.type == TransactionType.SPENT }

        assert(spends.size == 1)
        assert(spendsRepository.getSpentFromDailyBudget().first() == 20.toBigDecimal().setScale(2))
    }

    // Add spent and remove in another day
    @Test
    fun removeSpendInAnotherDayTest() = runTest {
        setBudget()

        val spend = Transaction(
            type = TransactionType.SPENT,
            value = 10.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(spend)

        rewindTime(1)
        distributeBudget()

        spendsRepository.removeSpent(spend)
        val spends = spendsRepository.getAllSpends().first().filter { it.type == TransactionType.SPENT }

        assert(spends.isEmpty())
        assert(spendsRepository.getSpentFromDailyBudget().first() == 0.toBigDecimal().setScale(2))
        assert(spendsRepository.nextDayBudget() == 111.11.toBigDecimal().setScale(2))
        assert(spendsRepository.getSpent().first() == 0.toBigDecimal().setScale(2))
    }

    // Cancel remove spent
    @Test
    fun removeAndReturnSpentTest() = runTest {
        setBudget()

        val spend = Transaction(
            type = TransactionType.SPENT,
            value = 10.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(spend)
        val removed = spendsRepository.removeSpent(spend)!!
        spendsRepository.undoRemove(removed)
        val spends = spendsRepository.getAllSpends().first().filter { it.type == TransactionType.SPENT }

        assert(spends.contains(spend))
        assert(spends.size == 1)
        assert(spendsRepository.getSpentFromDailyBudget().first() == 10.toBigDecimal().setScale(2))
    }

    // Cancel remove spent in another day
    @Test
    fun removeAndReturnSpentInAnotherDayTest() = runTest {
        setBudget()

        val spend = Transaction(
            type = TransactionType.SPENT,
            value = 10.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(spend)

        rewindTime(1)
        distributeBudget()

        val removed = spendsRepository.removeSpent(spend)!!
        spendsRepository.undoRemove(removed)
        val spends = spendsRepository.getAllSpends().first().filter { it.type == TransactionType.SPENT }

        assert(spends.contains(spend))
        assert(spends.size == 1)
        assert(spendsRepository.getSpentFromDailyBudget().first() == 0.toBigDecimal().setScale(2))
        assert(spendsRepository.getSpent().first() == 10.toBigDecimal().setScale(2))
        // Exact undo: the daily budget is the pre-removal value, not re-derived.
        assert(spendsRepository.getDailyBudget().first() == 110.toBigDecimal().setScale(2))
    }

    // Change day of spent
    @Test
    fun changeDayOfSpentTest() = runTest {
        setBudget()

        val spend = Transaction(
            type = TransactionType.SPENT,
            value = 10.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(spend)

        rewindTime(2)

        distributeBudget()

        spendsRepository.removeSpent(spend)

        assert(spendsRepository.getSpentFromDailyBudget().first() == 0.toBigDecimal().setScale(2))

        spendsRepository.addSpent(spend.copy(date = currentDateUseCase.value))

        assert(spendsRepository.getSpentFromDailyBudget().first() == 10.toBigDecimal().setScale(2))
    }

    // Edit today's spent value atomically (old value subtracted, new added)
    @Test
    fun editSpentValueTest() = runTest {
        setBudget()

        val spend = Transaction(
            type = TransactionType.SPENT,
            value = 10.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(spend)

        val edited = spend.copy(value = 25.toBigDecimal())
        spendsRepository.editSpent(spend, edited)

        val spends = spendsRepository.getAllSpends().first().filter { it.type == TransactionType.SPENT }
        assert(spends.size == 1)
        assert(spends.contains(edited))
        assert(spendsRepository.getSpentFromDailyBudget().first() == 25.toBigDecimal().setScale(2))
    }

    // Edit today's spent comment keeps counter unchanged
    @Test
    fun editSpentCommentOnlyTest() = runTest {
        setBudget()

        val spend = Transaction(
            type = TransactionType.SPENT,
            value = 10.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(spend)

        val edited = spend.copy(comment = "coffee")
        spendsRepository.editSpent(spend, edited)

        val spends = spendsRepository.getAllSpends().first().filter { it.type == TransactionType.SPENT }
        assert(spends.size == 1)
        assert(spendsRepository.getSpentFromDailyBudget().first() == 10.toBigDecimal().setScale(2))
    }

    // Edit today's spent does not drift the counter (regression: separate remove+add race)
    @Test
    fun editSpentDoesNotDoubleCountTest() = runTest {
        setBudget()

        val spend = Transaction(
            type = TransactionType.SPENT,
            value = 10.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(spend)

        spendsRepository.editSpent(spend, spend.copy(value = 15.toBigDecimal()))
        val afterFirst = spendsRepository.getSpentFromDailyBudget().first()
        assert(afterFirst == 15.toBigDecimal().setScale(2))

        val second = spendsRepository.getAllSpends().first()
            .filter { it.type == TransactionType.SPENT }.first()
        spendsRepository.editSpent(second, second.copy(value = 5.toBigDecimal()))

        assert(spendsRepository.getSpentFromDailyBudget().first() == 5.toBigDecimal().setScale(2))
        assert(spendsRepository.getAllSpends().first().filter { it.type == TransactionType.SPENT }.size == 1)
    }

    // Undo restores the same uid and the counters captured at removal time, even when a
    // day rollover (fold) ran in between - no re-derivation from dates.
    @Test
    fun undoRestoresUidAndExactCountersAcrossRollover() = runTest {
        setBudget()

        val spend = Transaction(
            type = TransactionType.SPENT,
            value = 10.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(spend)
        val uid = spend.uid
        val dailyBudgetBefore = spendsRepository.getDailyBudget().first()
        val spentFromDailyBudgetBefore = spendsRepository.getSpentFromDailyBudget().first()
        val spentBefore = spendsRepository.getSpent().first()

        val removed = spendsRepository.removeSpent(spend)!!
        assert(spendsRepository.getAllSpends().first().none { it.uid == uid })

        rewindTime(1)
        distributeBudget() // re-derives the daily budget for the rolled-over day
        // The only spend was removed above, so there is nothing left to fold into
        // `spent`; the rollover's observable effect here is the re-derived daily budget.
        assert(spendsRepository.getDailyBudget().first() != dailyBudgetBefore)

        spendsRepository.undoRemove(removed)

        val restored = spendsRepository.getAllSpends().first().single()
        assert(restored.uid == uid)
        assert(spendsRepository.getDailyBudget().first() == dailyBudgetBefore)
        assert(spendsRepository.getSpentFromDailyBudget().first() == spentFromDailyBudgetBefore)
        assert(spendsRepository.getSpent().first() == spentBefore)
    }

    @Test
    fun undoRestoresDeletedSpendingWithoutOverwritingNewerSpending() = runTest {
        setBudget()

        val original = Transaction(
            type = TransactionType.SPENT,
            value = 100.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(original)
        val removed = spendsRepository.removeSpent(original)!!

        val newer = Transaction(
            type = TransactionType.SPENT,
            value = 20.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(newer)
        assert(spendsRepository.getSpentFromDailyBudget().first() == 20.toBigDecimal().setScale(2))

        spendsRepository.undoRemove(removed)

        val spends = spendsRepository.getAllSpends().first().filter { it.type == TransactionType.SPENT }
        assert(spends.map { it.value.stripTrailingZeros().toPlainString() }.toSet() ==
            setOf("100", "20"))
        assert(spendsRepository.getSpentFromDailyBudget().first() == 120.toBigDecimal().setScale(2))
    }

    @Test
    fun undoDoesNotOverwriteManualDailyBudgetChange() = runTest {
        setBudget()

        val original = Transaction(
            type = TransactionType.SPENT,
            value = 10.toBigDecimal(),
            date = currentDateUseCase.value,
        )
        spendsRepository.addSpent(original)
        val removed = spendsRepository.removeSpent(original)!!

        // Manual user change after the removal must survive undo: it bumps the budget
        // revision, so undo restores the spending counters without restoring the old
        // daily budget snapshot.
        spendsRepository.setDailyBudget(50.toBigDecimal())
        assert(spendsRepository.getDailyBudget().first() == 50.toBigDecimal().setScale(2))

        spendsRepository.undoRemove(removed)

        val spends = spendsRepository.getAllSpends().first().filter { it.type == TransactionType.SPENT }
        assert(spends.map { it.uid } == listOf(original.uid))
        assert(spendsRepository.getDailyBudget().first() == 50.toBigDecimal().setScale(2))
        assert(spendsRepository.getSpentFromDailyBudget().first() == 10.toBigDecimal().setScale(2))
    }
}