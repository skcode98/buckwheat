package com.danilkinkin.buckwheat.agent

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LocalPromptPrivacyTest {
    @Test fun questionsKeepFinancialIntentWithoutIdentifiers() {
        val text = "Show spending for Nina Patel in Mumbai, 14 Lake Lane, otp 958372 CVV 456 card 4111 1111 1111 1111"
        assertEquals("show spending for in", LocalPromptPrivacy.question(text))
    }

    @Test fun nestedPrivateFieldsNeverEnterTheModelFacts() {
        val input = JSONObject("""{"totalSpent":"175.50","transactions":[{"comment":"Rita 45 Hill Road","amount":"175.50"}],"accounts":[{"name":"4567"}],"query":"Delhi"}""")
        val filtered = LocalPromptPrivacy.facts(input).toString()
        for (secret in listOf("Rita", "Hill", "4567", "Delhi")) assertFalse(filtered.contains(secret))
        assertTrue(filtered.contains("175.50"))
        assertTrue(input.toString().contains("Rita"))
    }
}
