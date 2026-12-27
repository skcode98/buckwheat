package com.danilkinkin.buckwheat.agent

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LocalPromptPrivacyTest {
    @Test fun questionsKeepFinancialIntentWithoutIdentifiers() {
        val text = "Show spending for Nina Patel in Mumbai, 14 Lake Lane, otp 958372 CVV 456 card 4111 1111 1111 1111"
        assertEquals("show spending for in", LocalPromptPrivacy.question(text))
    }

    @Test fun builtInCategoryNamesSurviveTheFactsFilter() {
        val input = JSONObject("""{"categories":[{"category":"FOOD","total":"3860.00"},{"category":"TRANSPORT","total":"5546.00"}],"note":"top merchant"}""")
        val filtered = LocalPromptPrivacy.facts(input).toString()
        assertTrue(filtered.contains("FOOD"))
        assertTrue(filtered.contains("TRANSPORT"))
        assertTrue(filtered.contains("top merchant"))
        assertFalse(filtered.contains("[private]"))
    }

    @Test fun customCategoryNameIsStillRedacted() {
        val input = JSONObject("""{"categories":[{"category":"Nina Salon","total":"10.00"}]}""")
        val filtered = LocalPromptPrivacy.facts(input).toString()
        assertFalse(filtered.contains("Nina"))
        assertTrue(filtered.contains("[private]"))
    }

    @Test fun nestedPrivateFieldsNeverEnterTheModelFacts() {
        val input = JSONObject("""{"totalSpent":"175.50","transactions":[{"comment":"Rita 45 Hill Road","amount":"175.50"}],"accounts":[{"name":"4567"}],"query":"Delhi"}""")
        val filtered = LocalPromptPrivacy.facts(input).toString()
        for (secret in listOf("Rita", "Hill", "4567", "Delhi")) assertFalse(filtered.contains(secret))
        assertTrue(filtered.contains("175.50"))
        assertTrue(input.toString().contains("Rita"))
    }
}
