package com.danilkinkin.buckwheat.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.tools.ToolsStore
import com.danilkinkin.buckwheat.tools.LoanPolarity
import com.danilkinkin.buckwheat.data.dao.SavingsGoalDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.stateIn
import com.danilkinkin.buckwheat.tools.goalAllocationComment
import com.danilkinkin.buckwheat.tools.goalLoanTotals
import com.danilkinkin.buckwheat.tools.GoalLoanRow
import com.danilkinkin.buckwheat.tools.GoalLoanTotals
import com.danilkinkin.buckwheat.tools.linkedGoalContributions
import com.danilkinkin.buckwheat.data.entities.SavingsGoal
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.notifications.GoalProgressNotifier
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.math.BigDecimal
import java.util.Date
import javax.inject.Inject

@HiltViewModel
class GoalsViewModel @Inject constructor(
    private val savingsGoalDao: SavingsGoalDao,
    private val spendsRepository: SpendsRepository,
    private val settingsRepository: SettingsRepository,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {
    val goals: StateFlow<List<SavingsGoal>> = savingsGoalDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Per-goal sum of linked allocation transactions (rows with the goal's allocation comment). */
    val linkedByGoal: StateFlow<Map<Long, BigDecimal>> = combine(
        goals,
        spendsRepository.getAllSpends(),
    ) { goalList, spends ->
        val rows = spends.map { it.comment to it.value }
        goalList.associate { goal -> goal.id to linkedGoalContributions(goal.name, rows) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /** Per-goal loan polarity (lent/borrowed) kept in ToolsStore, not the DB schema. */
    private val _loanPolarities = MutableStateFlow(ToolsStore.goalLoans(appContext))
    val loanPolarities: StateFlow<Map<Long, LoanPolarity>> = _loanPolarities

    /** Transaction-derived repayment totals for loan goals; the target remains the principal. */
    val loanStatsByGoal: StateFlow<Map<Long, GoalLoanTotals>> = combine(
        goals,
        spendsRepository.getAllTransactions(),
        _loanPolarities,
    ) { goalList, transactions, polarities ->
        val rows = transactions.map {
            GoalLoanRow(
                comment = it.comment,
                amount = it.value,
                income = it.type == TransactionType.INCOME,
            )
        }
        goalList.associate { goal ->
            val polarity = polarities[goal.id] ?: LoanPolarity.NONE
            goal.id to goalLoanTotals(goal.targetAmount, goal.name, rows, polarity)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    fun setGoalLoan(goalId: Long, polarity: LoanPolarity) {
        val current = _loanPolarities.value
        val updated = if (polarity == LoanPolarity.NONE) current - goalId else current + (goalId to polarity)
        _loanPolarities.value = updated
        ToolsStore.setGoalLoans(appContext, updated)
    }

    private val _goalCompletedEvents = MutableSharedFlow<SavingsGoal>(extraBufferCapacity = 1)
    val goalCompletedEvents: SharedFlow<SavingsGoal> = _goalCompletedEvents

    private val _allocationErrors = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val allocationErrors: SharedFlow<String> = _allocationErrors

    fun addGoal(
        name: String,
        targetAmount: BigDecimal,
        deadline: Date? = null,
        loanPolarity: LoanPolarity = LoanPolarity.NONE,
    ) {
        if (name.isBlank() || targetAmount <= BigDecimal.ZERO) return
        viewModelScope.launch {
            val id = savingsGoalDao.insert(
                SavingsGoal(
                    name = name.trim(),
                    targetAmount = targetAmount,
                    deadline = deadline,
                )
            )
            if (loanPolarity != LoanPolarity.NONE) setGoalLoan(id, loanPolarity)
        }
    }

    // Serializes allocateToGoal so a check-then-act race can't double-spend the budget:
    // two concurrent allocations previously both read `budgetRest`, both passed the
    // `budgetRest < amount` check, and together exceeded the rest. All checks and writes
    // for a goal allocation now happen inside a single lock.
    private val allocationMutex = Mutex()

    fun allocateToGoal(goalId: Long, amount: BigDecimal) {
        if (amount <= BigDecimal.ZERO) return
        viewModelScope.launch {
            allocationMutex.withLock {
                allocateLocked(goalId, amount)
            }
        }
    }

    // Moves whatever is left of today's daily allowance into the goal. The leftover is
    // `dailyBudget - spentFromDailyBudget` (never negative); when nothing is left this is a
    // no-op. Reuses the same mutex-guarded allocation path so it can't race a manual allocation.
    fun autoAllocateLeftoverToGoal(goalId: Long): Job {
        return viewModelScope.launch {
            allocationMutex.withLock {
                val goal = savingsGoalDao.getById(goalId) ?: return@withLock
                if (goal.completed) return@withLock

                val leftover = dailyLeftover(
                    spendsRepository.getDailyBudget().first(),
                    spendsRepository.getSpentFromDailyBudget().first(),
                )
                val remaining = (goal.targetAmount - goal.currentAmount).max(BigDecimal.ZERO)
                val amount = leftover.min(remaining)
                if (amount <= BigDecimal.ZERO) return@withLock
                allocateLocked(goalId, amount)
            }
        }
    }

    fun recordLoanPayment(goalId: Long, amount: BigDecimal) {
        if (amount <= BigDecimal.ZERO) return
        viewModelScope.launch {
            allocationMutex.withLock {
                recordLoanPaymentLocked(goalId, amount)
            }
        }
    }

    private suspend fun recordLoanPaymentLocked(goalId: Long, amount: BigDecimal) {
        val goal = savingsGoalDao.getById(goalId) ?: return
        val polarity = _loanPolarities.value[goalId] ?: LoanPolarity.NONE
        if (polarity == LoanPolarity.NONE) {
            _allocationErrors.tryEmit(
                appContext.getString(com.danilkinkin.buckwheat.R.string.tools_goal_loan_payment_failed),
            )
            return
        }

        // A repayment moves in the opposite direction from the original loan principal.
        // The same goal marker keeps the row linked without a schema/foreign-key change.
        val payment = Transaction(
            type = if (polarity == LoanPolarity.LENT) TransactionType.INCOME else TransactionType.SPENT,
            value = amount,
            date = Date(),
            comment = goalAllocationComment(goal.name),
        )
        val result = spendsRepository.addSpent(payment)
        if (result.blocked || payment.uid == 0) {
            _allocationErrors.tryEmit(
                appContext.getString(com.danilkinkin.buckwheat.R.string.tools_goal_loan_payment_failed),
            )
            return
        }

        val newAmount = goal.currentAmount + amount
        val completed = newAmount >= goal.targetAmount
        val updatedGoal = goal.copy(currentAmount = newAmount, completed = completed)
        savingsGoalDao.update(updatedGoal)
        if (completed && !goal.completed) {
            _goalCompletedEvents.tryEmit(updatedGoal)
        }
        notifyMilestone(goal.id, updatedGoal)
    }

    private suspend fun allocateLocked(goalId: Long, amount: BigDecimal) {
        val goal = savingsGoalDao.getById(goalId) ?: return
        val budgetRest = spendsRepository.howMuchBudgetRest()
        if (budgetRest < amount) {
            _allocationErrors.tryEmit(appContext.getString(com.danilkinkin.buckwheat.R.string.goal_allocate_insufficient_budget))
            return
        }
        // Record the spend first: crediting the goal before the row exists would claim
        // savings that never left the budget when the write fails or is blocked.
        val spend = Transaction(
            type = TransactionType.SPENT,
            value = amount,
            date = Date(),
            comment = goalAllocationComment(goal.name),
        )
        val result = spendsRepository.addSpent(spend)
        if (result.blocked || spend.uid == 0) {
            _allocationErrors.tryEmit(appContext.getString(com.danilkinkin.buckwheat.R.string.goal_allocate_failed))
            return
        }
        val newAmount = goal.currentAmount + amount
        val completed = newAmount >= goal.targetAmount
        val updatedGoal = goal.copy(currentAmount = newAmount, completed = completed)
        savingsGoalDao.update(updatedGoal)
        if (completed && !goal.completed) {
            _goalCompletedEvents.tryEmit(updatedGoal)
        }
        notifyMilestone(goal.id, updatedGoal)
    }

    // Posts a progress nudge when the allocation crossed a milestone that has not been
    // announced yet for this goal. Only the highest newly reached milestone is announced,
    // and the bucket is persisted so the same milestone never notifies twice.
    private suspend fun notifyMilestone(goalId: Long, goal: SavingsGoal) {
        val notified = settingsRepository.getGoalNotifiedMilestones()
        val lastBucket = notified[goalId] ?: 0
        val newBucket = goalMilestoneBucket(goalProgressPercent(goal))
        val milestone = highestNewlyCrossedMilestone(lastBucket, newBucket) ?: return
        val currency = spendsRepository.getCurrency().first()
        GoalProgressNotifier.notify(
            appContext,
            buildGoalNudgeMessage(appContext, goal, milestone, currency),
        )
        settingsRepository.setGoalNotifiedMilestones(notified + (goalId to newBucket))
    }

    fun deleteGoal(id: Long) {
        viewModelScope.launch {
            savingsGoalDao.deleteById(id)
            if (loanPolarities.value.containsKey(id)) setGoalLoan(id, LoanPolarity.NONE)
            val notified = settingsRepository.getGoalNotifiedMilestones()
            if (notified.containsKey(id)) {
                settingsRepository.setGoalNotifiedMilestones(notified - id)
            }
        }
    }

    fun updateGoal(id: Long, name: String, targetAmount: BigDecimal, deadline: Date?) {
        if (name.isBlank() || targetAmount <= BigDecimal.ZERO) return
        viewModelScope.launch {
            val goal = savingsGoalDao.getById(id) ?: return@launch
            val completed = goal.currentAmount >= targetAmount
            savingsGoalDao.update(
                goal.copy(
                    name = name.trim(),
                    targetAmount = targetAmount,
                    deadline = deadline,
                    completed = completed,
                )
            )
        }
    }
}
