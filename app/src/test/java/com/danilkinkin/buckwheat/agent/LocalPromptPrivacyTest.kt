package com.danilkinkin.buckwheat.agent

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LocalPromptPrivacyTest {
    @Test fun onDeviceQuestionKeepsMerchantAndDetails() {
        val text = "How much did I spend at Nina Patel Cafe yesterday?"
        assertEquals(text, LocalPromptPrivacy.question("  $text  "))
        assertEquals("finance summary", LocalPromptPrivacy.question("   "))
    }

    @Test fun onDeviceFactsKeepCommentsAndNames() {
        val input = JSONObject("""{"transactions":[{"comment":"Rita 45 Hill Road","amount":"175.50"}],"accounts":[{"name":"4567"}]}""")
        val output = LocalPromptPrivacy.facts(input)
        assertEquals("Rita 45 Hill Road", output.getJSONArray("transactions").getJSONObject(0).getString("comment"))
        assertEquals("4567", output.getJSONArray("accounts").getJSONObject(0).getString("name"))
        assertFalse(output.toString().contains("[private]"))
    }
}
