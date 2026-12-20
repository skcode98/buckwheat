package com.danilkinkin.buckwheat.rules

import androidx.annotation.StringRes
import com.danilkinkin.buckwheat.R

// A preset rule. Names/descriptions are string resources (localized); the
// conditions/actions are plain typed data. "Add template" inserts a row with
// isTemplate = true and isActive = false, so nothing automates until the user
// reviews and enables it - no seed migration needed.
data class RuleTemplate(
    @StringRes val nameRes: Int,
    @StringRes val descriptionRes: Int,
    val conditions: List<RuleCondition>,
    val actions: List<RuleAction>,
)

object RuleTemplates {

    val all: List<RuleTemplate> = listOf(
        RuleTemplate(
            nameRes = R.string.rules_template_salary,
            descriptionRes = R.string.rules_template_salary_desc,
            conditions = listOf(
                RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "INCOME"),
                RuleCondition(RuleField.COMMENT, RuleOperator.CONTAINS, "salary"),
            ),
            actions = listOf(RuleAction(RuleActionType.APPEND_TAG, "salary")),
        ),
        RuleTemplate(
            nameRes = R.string.rules_template_rent,
            descriptionRes = R.string.rules_template_rent_desc,
            conditions = listOf(
                RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT"),
                RuleCondition(RuleField.COMMENT, RuleOperator.CONTAINS, "rent"),
            ),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "BILLS")),
        ),
        RuleTemplate(
            nameRes = R.string.rules_template_fuel,
            descriptionRes = R.string.rules_template_fuel_desc,
            conditions = listOf(
                RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT"),
                RuleCondition(RuleField.COMMENT, RuleOperator.CONTAINS, "fuel"),
            ),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "TRANSPORT")),
        ),
        RuleTemplate(
            nameRes = R.string.rules_template_subscription,
            descriptionRes = R.string.rules_template_subscription_desc,
            conditions = listOf(
                RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT"),
                RuleCondition(RuleField.COMMENT, RuleOperator.CONTAINS, "subscription"),
            ),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "ENTERTAINMENT")),
        ),
        RuleTemplate(
            nameRes = R.string.rules_template_pharmacy,
            descriptionRes = R.string.rules_template_pharmacy_desc,
            conditions = listOf(
                RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT"),
                RuleCondition(RuleField.COMMENT, RuleOperator.CONTAINS, "pharmacy"),
            ),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "HEALTH")),
        ),
        RuleTemplate(
            nameRes = R.string.rules_template_hospital,
            descriptionRes = R.string.rules_template_hospital_desc,
            conditions = listOf(
                RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT"),
                RuleCondition(RuleField.COMMENT, RuleOperator.CONTAINS, "hospital"),
            ),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "HEALTH")),
        ),
        RuleTemplate(
            nameRes = R.string.rules_template_emi,
            descriptionRes = R.string.rules_template_emi_desc,
            conditions = listOf(
                RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT"),
                RuleCondition(RuleField.COMMENT, RuleOperator.CONTAINS, "emi"),
            ),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "BILLS")),
        ),
        RuleTemplate(
            nameRes = R.string.rules_template_cash,
            descriptionRes = R.string.rules_template_cash_desc,
            conditions = listOf(
                RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT"),
                RuleCondition(RuleField.COMMENT, RuleOperator.CONTAINS, "atm"),
            ),
            actions = listOf(RuleAction(RuleActionType.APPEND_TAG, "cash")),
        ),
        RuleTemplate(
            nameRes = R.string.rules_template_large,
            descriptionRes = R.string.rules_template_large_desc,
            conditions = listOf(
                RuleCondition(RuleField.AMOUNT, RuleOperator.GREATER_THAN, "5000"),
            ),
            actions = listOf(RuleAction(RuleActionType.APPEND_TAG, "large")),
        ),
    )
}
