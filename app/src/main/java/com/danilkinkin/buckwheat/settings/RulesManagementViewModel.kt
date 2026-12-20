package com.danilkinkin.buckwheat.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.data.dao.RuleDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.RuleApplication
import com.danilkinkin.buckwheat.data.entities.TransactionRule
import com.danilkinkin.buckwheat.di.GetCurrentDateUseCase
import com.danilkinkin.buckwheat.rules.RuleAction
import com.danilkinkin.buckwheat.rules.RuleCondition
import com.danilkinkin.buckwheat.rules.RuleJson
import com.danilkinkin.buckwheat.rules.RuleTemplate
import com.danilkinkin.buckwheat.rules.RuleTx
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val AUDIT_LIST_SIZE = 25

// One-shot feedback for the sheet; the UI maps it to a localized message.
enum class RulesEvent { RULE_SAVED, RULE_DELETED, UNDONE, UNDO_UNAVAILABLE }

@HiltViewModel
class RulesManagementViewModel @Inject constructor(
    private val ruleDao: RuleDao,
    private val transactionDao: TransactionDao,
    private val getCurrentDateUseCase: GetCurrentDateUseCase,
) : ViewModel() {

    val rules: StateFlow<List<TransactionRule>> = ruleDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val applications: StateFlow<List<RuleApplication>> =
        ruleDao.getRecentApplications(AUDIT_LIST_SIZE)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val event: MutableStateFlow<RulesEvent?> = MutableStateFlow(null)

    fun consumeEvent() {
        event.value = null
    }

    fun saveRule(
        id: Long?,
        name: String,
        description: String,
        priority: Int,
        isActive: Boolean,
        conditions: List<RuleCondition>,
        actions: List<RuleAction>,
    ) {
        val trimmed = name.trim()
        // A rule without conditions would match everything; the engine refuses it too.
        if (trimmed.isEmpty() || conditions.isEmpty() || actions.isEmpty()) return
        viewModelScope.launch {
            val now = getCurrentDateUseCase()
            val existing = id?.let { ruleDao.getById(it) }
            if (existing != null) {
                ruleDao.update(
                    existing.copy(
                        name = trimmed,
                        description = description.trim(),
                        priority = priority,
                        isActive = isActive,
                        conditionsJson = RuleJson.encodeConditions(conditions),
                        actionsJson = RuleJson.encodeActions(actions),
                        updatedAt = now,
                    // id is a body property: copy() resets it to 0 and the UPDATE would
                    // silently hit no rows.
                    ).also { it.id = existing.id },
                )
            } else {
                ruleDao.insert(
                    TransactionRule(
                        name = trimmed,
                        description = description.trim(),
                        priority = priority,
                        isActive = isActive,
                        isTemplate = false,
                        conditionsJson = RuleJson.encodeConditions(conditions),
                        actionsJson = RuleJson.encodeActions(actions),
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
            }
            event.value = RulesEvent.RULE_SAVED
        }
    }

    fun setActive(rule: TransactionRule, active: Boolean) {
        viewModelScope.launch {
            ruleDao.setActive(rule.id, active, getCurrentDateUseCase())
        }
    }

    fun deleteRule(rule: TransactionRule) {
        viewModelScope.launch {
            ruleDao.deleteById(rule.id)
            event.value = RulesEvent.RULE_DELETED
        }
    }

    // Templates are inserted inactive: nothing automates until the user reviews
    // and enables the rule. Name/description are already localized by the UI.
    fun addTemplate(template: RuleTemplate, name: String, description: String) {
        viewModelScope.launch {
            val now = getCurrentDateUseCase()
            ruleDao.insert(
                TransactionRule(
                    name = name,
                    description = description,
                    priority = 100,
                    isActive = false,
                    isTemplate = true,
                    conditionsJson = RuleJson.encodeConditions(template.conditions),
                    actionsJson = RuleJson.encodeActions(template.actions),
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            event.value = RulesEvent.RULE_SAVED
        }
    }

    // Restores the before-values of one audit row, only while the transaction
    // still matches the signature captured at apply time (editSpent regenerates
    // the uid, so the uid alone is not proof of identity).
    fun undo(application: RuleApplication) {
        viewModelScope.launch {
            val uid = application.transactionUid
            val transaction = uid?.let { transactionDao.getById(it) }
            if (transaction == null ||
                RuleTx.from(transaction).signature() != application.transactionSignature
            ) {
                event.value = RulesEvent.UNDO_UNAVAILABLE
                return@launch
            }

            var restored = requireNotNull(transaction)
            RuleJson.decodeChanges(application.fieldsModifiedJson).forEach { change ->
                restored = when (change.field) {
                    // The audit row does not store the old provenance; unknown is honest.
                    "category" -> restored.copy(category = change.before, categorySource = null)
                    "comment" -> restored.copy(comment = change.before.orEmpty())
                    "accountId" -> restored.copy(accountId = change.before?.toLongOrNull())
                    else -> restored
                }
            }
            transactionDao.update(restored.also { it.uid = transaction.uid })
            ruleDao.deleteApplication(application.id)
            event.value = RulesEvent.UNDONE
        }
    }
}
