package com.danilkinkin.buckwheat.rules

import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.TransactionRule

// One audit row the engine wants written. The repository stamps the final
// transaction uid and signature when it persists them.
data class RuleApplicationDraft(
    val ruleId: Long,
    val ruleName: String,
    val changes: List<RuleFieldChange> = emptyList(),
    val blocked: Boolean = false,
)

data class RuleEvaluation(
    val tx: RuleTx,
    val blockedByRuleName: String? = null,
    val applications: List<RuleApplicationDraft> = emptyList(),
) {
    val blocked: Boolean get() = blockedByRuleName != null
}

// Pure rule evaluation: no Android, no database, no coroutines.
//
// Ordering is priority ASC then id ASC. Every condition of a rule is ANDed
// (the Cashiro "KISS" semantics). Actions run in declaration order against a
// mutable copy, and BLOCK stops all further rule evaluation while still being
// audited. A rule without conditions never matches: an empty condition list
// would otherwise quietly automate every transaction.
object RuleEngine {

    fun evaluate(rules: List<TransactionRule>, tx: RuleTx): RuleEvaluation {
        var current = tx
        val applications = mutableListOf<RuleApplicationDraft>()
        var blockedBy: String? = null

        val ordered = rules
            .filter { it.isActive }
            .sortedWith(compareBy({ it.priority }, { it.id }))

        for (rule in ordered) {
            if (blockedBy != null) break

            val conditions = RuleJson.decodeConditions(rule.conditionsJson)
            if (conditions.isEmpty() || !conditions.all { it.matches(current) }) continue

            val changes = mutableListOf<RuleFieldChange>()
            var blocked = false
            for (action in RuleJson.decodeActions(rule.actionsJson)) {
                when (action.type) {
                    RuleActionType.SET_CATEGORY -> {
                        val newCategory = action.value.trim().ifBlank { null }
                        if (current.category != newCategory) {
                            changes += RuleFieldChange("category", current.category, newCategory)
                            current = current.copy(
                                category = newCategory,
                                // Provenance follows the assignment: a rule-set category is
                                // never mistaken for a user choice by merchant memory.
                                categorySource = newCategory?.let { CategorySource.RULE },
                            )
                        }
                    }

                    RuleActionType.APPEND_TAG -> {
                        val newComment = appendTag(current.comment, action.value)
                        if (newComment != current.comment) {
                            changes += RuleFieldChange("comment", current.comment, newComment)
                            current = current.copy(comment = newComment)
                        }
                    }

                    RuleActionType.REMOVE_TAG -> {
                        val newComment = removeTag(current.comment, action.value)
                        if (newComment != current.comment) {
                            changes += RuleFieldChange("comment", current.comment, newComment)
                            current = current.copy(comment = newComment)
                        }
                    }

                    RuleActionType.SET_ACCOUNT -> {
                        val newAccountId = action.value.trim().toLongOrNull()
                        if (newAccountId != null && current.accountId != newAccountId) {
                            changes += RuleFieldChange(
                                "accountId",
                                current.accountId?.toString(),
                                newAccountId.toString(),
                            )
                            current = current.copy(accountId = newAccountId)
                        }
                    }

                    RuleActionType.BLOCK -> {
                        blocked = true
                        blockedBy = rule.name
                    }
                }
                // BLOCK is terminal: later actions of the same rule do not run.
                if (blocked) break
            }

            applications += RuleApplicationDraft(
                ruleId = rule.id,
                ruleName = rule.name,
                changes = changes,
                blocked = blocked,
            )
        }

        return RuleEvaluation(
            tx = current,
            blockedByRuleName = blockedBy,
            applications = applications,
        )
    }
}
