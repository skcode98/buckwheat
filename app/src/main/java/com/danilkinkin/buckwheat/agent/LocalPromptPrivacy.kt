package com.danilkinkin.buckwheat.agent

import org.json.JSONObject

// The chat model runs fully on-device over the user's own encrypted database, so
// comments, merchants and account labels are sent as-is. Cloud paths keep their
// own separate redaction.
internal object LocalPromptPrivacy {
    private const val MAX_QUESTION_CHARS = 4000

    fun question(raw: String): String =
        raw.trim().take(MAX_QUESTION_CHARS).ifBlank { "finance summary" }

    fun facts(raw: JSONObject): JSONObject = JSONObject(raw.toString())
}
