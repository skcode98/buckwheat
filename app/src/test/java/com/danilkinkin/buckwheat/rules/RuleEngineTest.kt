package com.danilkinkin.buckwheat.rules

import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionRule
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

// Pure JVM tests: org.json comes from the test dependency bundle, no Robolectric.
class RuleEngineTest {

    private fun rule(
        id: Long,
        name: String = "rule-$id",
        priority: Int = 100,
        active: Boolean = true,
        conditions: List<RuleCondition>,
        actions: List<RuleAction>,
    ): TransactionRule = TransactionRule(
        name = name,
        priority = priority,
        isActive = active,
        conditionsJson = RuleJson.encodeConditions(conditions),
        actionsJson = RuleJson.encodeActions(actions),
        createdAt = Date(0),
        updatedAt = Date(0),
    ).also { it.id = id }

    private fun tx(
        value: String = "100.00",
        type: TransactionType = TransactionType.SPENT,
        category: String? = "FOOD",
        comment: String = "Coffee shop",
        accountId: Long? = 1L,
        date: Date = Date(0),
        categorySource: CategorySource? = null,
    ): RuleTx = RuleTx(
        type = type,
        value = BigDecimal(value),
        date = date,
        category = category,
        comment = comment,
        accountId = accountId,
        categorySource = categorySource,
    )

    // ---------- Operator matrix ----------

    @Test
    fun equalsIsCaseInsensitiveAndNumericAware() {
        assertTrue(RuleCondition(RuleField.CATEGORY, RuleOperator.EQUALS, "food").matches(tx()))
        assertFalse(RuleCondition(RuleField.CATEGORY, RuleOperator.EQUALS, "travel").matches(tx()))
        // "100" and "100.00" are the same money amount.
        assertTrue(RuleCondition(RuleField.AMOUNT, RuleOperator.EQUALS, "100").matches(tx()))
        assertFalse(RuleCondition(RuleField.AMOUNT, RuleOperator.EQUALS, "101").matches(tx()))
    }

    @Test
    fun textOperatorsMatchCaseInsensitively() {
        assertTrue(RuleCondition(RuleField.COMMENT, RuleOperator.CONTAINS, "coffee").matches(tx()))
        assertFalse(RuleCondition(RuleField.COMMENT, RuleOperator.NOT_CONTAINS, "coffee").matches(tx()))
        assertTrue(RuleCondition(RuleField.COMMENT, RuleOperator.STARTS_WITH, "COF").matches(tx()))
        assertTrue(RuleCondition(RuleField.COMMENT, RuleOperator.ENDS_WITH, "SHOP").matches(tx()))
        assertTrue(RuleCondition(RuleField.MERCHANT, RuleOperator.EQUALS, "coffee shop").matches(tx()))
    }

    @Test
    fun numericOperatorsCompareAmounts() {
        assertTrue(RuleCondition(RuleField.AMOUNT, RuleOperator.GREATER_THAN, "50").matches(tx()))
        assertFalse(RuleCondition(RuleField.AMOUNT, RuleOperator.GREATER_THAN, "100").matches(tx()))
        assertTrue(RuleCondition(RuleField.AMOUNT, RuleOperator.GREATER_OR_EQUAL, "100").matches(tx()))
        assertTrue(RuleCondition(RuleField.AMOUNT, RuleOperator.LESS_THAN, "100.01").matches(tx()))
        assertTrue(RuleCondition(RuleField.AMOUNT, RuleOperator.LESS_OR_EQUAL, "100").matches(tx()))
        // A non-numeric operand never matches a numeric comparison.
        assertFalse(RuleCondition(RuleField.AMOUNT, RuleOperator.GREATER_THAN, "lots").matches(tx()))
    }

    @Test
    fun inAndNotInUseCommaSeparatedValues() {
        assertTrue(RuleCondition(RuleField.CATEGORY, RuleOperator.IN, "travel, food").matches(tx()))
        assertFalse(RuleCondition(RuleField.CATEGORY, RuleOperator.IN, "travel, bills").matches(tx()))
        assertTrue(RuleCondition(RuleField.CATEGORY, RuleOperator.NOT_IN, "travel, bills").matches(tx()))
    }

    @Test
    fun emptyOperatorsTreatNullAndBlankAsEmpty() {
        assertTrue(RuleCondition(RuleField.CATEGORY, RuleOperator.IS_EMPTY, "").matches(tx(category = null)))
        assertTrue(RuleCondition(RuleField.CATEGORY, RuleOperator.IS_EMPTY, "").matches(tx(category = "")))
        assertFalse(RuleCondition(RuleField.CATEGORY, RuleOperator.IS_EMPTY, "").matches(tx()))
        assertTrue(RuleCondition(RuleField.CATEGORY, RuleOperator.IS_NOT_EMPTY, "").matches(tx()))
        assertTrue(RuleCondition(RuleField.ACCOUNT, RuleOperator.IS_EMPTY, "").matches(tx(accountId = null)))
    }

    @Test
    fun dayOfWeekMatchesNameOrNumber() {
        // 2024-01-01 was a Monday; build it in the default zone so the test is
        // timezone-independent.
        val date = Date.from(
            java.time.LocalDate.of(2024, 1, 1)
                .atStartOfDay(java.time.ZoneId.systemDefault())
                .toInstant(),
        )
        assertTrue(RuleCondition(RuleField.DAY_OF_WEEK, RuleOperator.EQUALS, "MONDAY").matches(tx(date = date)))
        assertTrue(RuleCondition(RuleField.DAY_OF_WEEK, RuleOperator.GREATER_OR_EQUAL, "1").matches(tx(date = date)))
        assertFalse(RuleCondition(RuleField.DAY_OF_WEEK, RuleOperator.EQUALS, "THURSDAY").matches(tx(date = date)))
    }

    // ---------- Engine semantics ----------

    @Test
    fun allConditionsAreAnded() {
        val matching = rule(
            1,
            conditions = listOf(
                RuleCondition(RuleField.CATEGORY, RuleOperator.EQUALS, "FOOD"),
                RuleCondition(RuleField.AMOUNT, RuleOperator.GREATER_THAN, "50"),
            ),
            actions = listOf(RuleAction(RuleActionType.APPEND_TAG, "big")),
        )
        val result = RuleEngine.evaluate(listOf(matching), tx())
        assertEquals(1, result.applications.size)
        assertEquals("Coffee shop big", result.tx.comment)

        val failing = rule(
            2,
            conditions = listOf(
                RuleCondition(RuleField.CATEGORY, RuleOperator.EQUALS, "FOOD"),
                RuleCondition(RuleField.AMOUNT, RuleOperator.GREATER_THAN, "500"),
            ),
            actions = listOf(RuleAction(RuleActionType.APPEND_TAG, "big")),
        )
        val noMatch = RuleEngine.evaluate(listOf(failing), tx())
        assertTrue(noMatch.applications.isEmpty())
        assertEquals("Coffee shop", noMatch.tx.comment)
    }

    @Test
    fun rulesRunInPriorityThenIdOrder() {
        val late = rule(
            1,
            name = "late",
            priority = 200,
            conditions = listOf(RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT")),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "LATE")),
        )
        val early = rule(
            2,
            name = "early",
            priority = 10,
            conditions = listOf(RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT")),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "EARLY")),
        )
        // Passed out of order on purpose.
        val result = RuleEngine.evaluate(listOf(late, early), tx())
        assertEquals(listOf("early", "late"), result.applications.map { it.ruleName })
        // Last writer wins: the higher-priority rule ran last.
        assertEquals("LATE", result.tx.category)
    }

    @Test
    fun priorityTiesBreakById() {
        val second = rule(
            5,
            name = "id-5",
            priority = 100,
            conditions = listOf(RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT")),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "FIVE")),
        )
        val first = rule(
            3,
            name = "id-3",
            priority = 100,
            conditions = listOf(RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT")),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "THREE")),
        )
        val result = RuleEngine.evaluate(listOf(second, first), tx())
        assertEquals(listOf("id-3", "id-5"), result.applications.map { it.ruleName })
        assertEquals("FIVE", result.tx.category)
    }

    @Test
    fun actionsApplyInDeclarationOrder() {
        val r = rule(
            1,
            conditions = listOf(RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT")),
            actions = listOf(
                RuleAction(RuleActionType.SET_CATEGORY, "BILLS"),
                RuleAction(RuleActionType.APPEND_TAG, "rent"),
                RuleAction(RuleActionType.APPEND_TAG, "monthly"),
            ),
        )
        val result = RuleEngine.evaluate(listOf(r), tx())
        assertEquals("BILLS", result.tx.category)
        assertEquals("Coffee shop rent monthly", result.tx.comment)
        assertEquals(
            listOf("category", "comment", "comment"),
            result.applications.single().changes.map { it.field },
        )
    }

    @Test
    fun appendTagDoesNotDuplicateAndRemoveTagWorks() {
        val append = rule(
            1,
            conditions = listOf(RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT")),
            actions = listOf(RuleAction(RuleActionType.APPEND_TAG, "coffee")),
        )
        // "coffee" already a token: comment unchanged, no audit change recorded.
        val result = RuleEngine.evaluate(listOf(append), tx(comment = "coffee shop"))
        assertEquals("coffee shop", result.tx.comment)
        assertTrue(result.applications.single().changes.isEmpty())

        val remove = rule(
            2,
            conditions = listOf(RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT")),
            actions = listOf(RuleAction(RuleActionType.REMOVE_TAG, "shop")),
        )
        assertEquals("Coffee", RuleEngine.evaluate(listOf(remove), tx()).tx.comment)
    }

    @Test
    fun blockStopsFurtherRulesAndIsAudited() {
        val blocker = rule(
            1,
            name = "no gambling",
            conditions = listOf(RuleCondition(RuleField.COMMENT, RuleOperator.CONTAINS, "casino")),
            actions = listOf(RuleAction(RuleActionType.BLOCK)),
        )
        val later = rule(
            2,
            name = "tag it",
            conditions = listOf(RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT")),
            actions = listOf(RuleAction(RuleActionType.APPEND_TAG, "tagged")),
        )
        val result = RuleEngine.evaluate(listOf(blocker, later), tx(comment = "casino night"))
        assertTrue(result.blocked)
        assertEquals("no gambling", result.blockedByRuleName)
        // The later rule never ran.
        assertEquals(1, result.applications.size)
        assertTrue(result.applications.single().blocked)
        assertEquals("casino night", result.tx.comment)
    }

    @Test
    fun setCategoryActionStampsRuleProvenance() {
        val set = rule(
            1,
            conditions = listOf(RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT")),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "BILLS")),
        )
        val result = RuleEngine.evaluate(listOf(set), tx(categorySource = CategorySource.AI))
        assertEquals("BILLS", result.tx.category)
        assertEquals(CategorySource.RULE, result.tx.categorySource)
        // The provenance travels back onto the persisted transaction.
        assertEquals(
            CategorySource.RULE,
            result.tx.applyTo(
                Transaction(
                    type = TransactionType.SPENT,
                    value = BigDecimal("100.00"),
                    date = Date(0),
                    category = "FOOD",
                    categorySource = CategorySource.AI,
                ),
            ).categorySource,
        )

        // Clearing the category clears the provenance too.
        val clear = rule(
            2,
            conditions = listOf(RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT")),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "")),
        )
        val cleared = RuleEngine.evaluate(listOf(clear), tx())
        assertNull(cleared.tx.category)
        assertNull(cleared.tx.categorySource)
    }

    @Test
    fun inactiveRuleIsSkipped() {
        val r = rule(
            1,
            active = false,
            conditions = listOf(RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT")),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "NOPE")),
        )
        val result = RuleEngine.evaluate(listOf(r), tx())
        assertTrue(result.applications.isEmpty())
        assertEquals("FOOD", result.tx.category)
    }

    @Test
    fun ruleWithoutConditionsNeverMatches() {
        val r = rule(
            1,
            conditions = emptyList(),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "ALL")),
        )
        val result = RuleEngine.evaluate(listOf(r), tx())
        assertTrue(result.applications.isEmpty())
        assertEquals("FOOD", result.tx.category)
    }

    @Test
    fun setAccountActionOnlyAcceptsNumbers() {
        val r = rule(
            1,
            conditions = listOf(RuleCondition(RuleField.TYPE, RuleOperator.EQUALS, "SPENT")),
            actions = listOf(
                RuleAction(RuleActionType.SET_ACCOUNT, "7"),
                RuleAction(RuleActionType.SET_ACCOUNT, "not-a-number"),
            ),
        )
        val result = RuleEngine.evaluate(listOf(r), tx())
        assertEquals(7L, result.tx.accountId)
        assertEquals(1, result.applications.single().changes.size)
    }

    // ---------- JSON serialization ----------

    @Test
    fun conditionAndActionJsonRoundTrips() {
        val conditions = listOf(
            RuleCondition(RuleField.AMOUNT, RuleOperator.GREATER_THAN, "500"),
            RuleCondition(RuleField.COMMENT, RuleOperator.CONTAINS, "rent"),
        )
        assertEquals(conditions, RuleJson.decodeConditions(RuleJson.encodeConditions(conditions)))

        val actions = listOf(
            RuleAction(RuleActionType.SET_CATEGORY, "BILLS"),
            RuleAction(RuleActionType.BLOCK, ""),
        )
        assertEquals(actions, RuleJson.decodeActions(RuleJson.encodeActions(actions)))

        val changes = listOf(
            RuleFieldChange("category", null, "FOOD"),
            RuleFieldChange("comment", "coffee", "coffee big"),
        )
        assertEquals(changes, RuleJson.decodeChanges(RuleJson.encodeChanges(changes)))
    }

    @Test
    fun malformedJsonDecodesToEmpty() {
        assertTrue(RuleJson.decodeConditions("{not json").isEmpty())
        assertTrue(RuleJson.decodeActions("42").isEmpty())
        assertTrue(RuleJson.decodeChanges(null).isEmpty())
        assertTrue(RuleJson.decodeConditions("").isEmpty())
    }

    @Test
    fun unknownFieldOrOperatorIsIgnored() {
        val json = "[{\"field\":\"NOPE\",\"operator\":\"EQUALS\",\"value\":\"x\"}," +
            "{\"field\":\"AMOUNT\",\"operator\":\"REGEX_MATCHES\",\"value\":\".*\"}," +
            "{\"field\":\"AMOUNT\",\"operator\":\"GREATER_THAN\",\"value\":\"10\"}]"
        val decoded = RuleJson.decodeConditions(json)
        assertEquals(
            listOf(RuleCondition(RuleField.AMOUNT, RuleOperator.GREATER_THAN, "10")),
            decoded,
        )

        // A rule whose conditions all decode to nothing never runs.
        val r = rule(
            1,
            conditions = listOf(RuleCondition(RuleField.AMOUNT, RuleOperator.GREATER_THAN, "10")),
            actions = listOf(RuleAction(RuleActionType.SET_CATEGORY, "X")),
        ).copy(conditionsJson = "[{\"field\":\"NOPE\",\"operator\":\"EQUALS\",\"value\":\"x\"}]")
        assertTrue(RuleEngine.evaluate(listOf(r), tx()).applications.isEmpty())
    }

    @Test
    fun templatesDecodeAndRoundTrip() {
        assertTrue(RuleTemplates.all.isNotEmpty())
        RuleTemplates.all.forEach { template ->
            assertTrue(template.conditions.isNotEmpty())
            assertTrue(template.actions.isNotEmpty())
            assertEquals(
                template.conditions,
                RuleJson.decodeConditions(RuleJson.encodeConditions(template.conditions)),
            )
            assertEquals(
                template.actions,
                RuleJson.decodeActions(RuleJson.encodeActions(template.actions)),
            )
        }
    }
}
