package com.danilkinkin.buckwheat.agent

import org.json.JSONArray
import org.json.JSONObject

// The deterministic router sees the complete input on device. Local generation
// only needs financial intent, resolved numeric facts and date ranges.
internal object LocalPromptPrivacy {
    private val vocabulary = """
        how much many did do does i my me we our is was are were have has can you show give tell list
        what where when why which who about for in on at of from to by with and or the a an if than
        last this next previous current prior today yesterday week month year quarter daily monthly weekly
        budget remaining left used over under safe spend spent spending expenses expense cost costs
        income earned savings saved save saving total average top biggest largest smallest highest lowest
        merchant merchants transaction transactions account accounts balance balances category categories
        compare comparison difference trend trends forecast breakdown summary status recurring bills
        goal goals progress target cut reduce more less increase decrease percent food transport groceries
        shopping utilities rent entertainment health travel other all recent latest explain predict
        hello hi hey thanks thank please help again also repeat details more
    """.trimIndent().split(Regex("""\s+""")).toSet()
    private val words = Regex("""[a-z]+""")
    private val numeric = Regex("""-?\d{1,12}(?:\.\d+)?""")
    private val date = Regex("""\d{4}-\d{2}-\d{2}""")

    fun question(raw: String): String = words.findAll(raw.lowercase())
        .map { it.value }.filter { it in vocabulary }.take(80).joinToString(" ")
        .ifBlank { "finance summary" }

    fun facts(raw: JSONObject): JSONObject {
        val safe = JSONObject()
        for (key in raw.keys()) {
            safe.put(key, filter(key, raw.get(key)))
        }
        return safe
    }

    private fun filter(key: String, value: Any): Any = when (value) {
        is JSONObject -> facts(value)
        is JSONArray -> JSONArray().apply {
            for (i in 0 until value.length()) put(filter(key, value.get(i)))
        }
        is String -> when {
            key in setOf("comment", "query", "merchant", "address", "location", "account") -> "[private]"
            // A numeric/date "name" is an account/card identifier, never a label.
            key == "name" && (date.matches(value) || numeric.matches(value)) -> "[private]"
            date.matches(value) || numeric.matches(value) -> value
            // Multi-word labels made only of finance vocabulary (built-in category
            // names via the "category" key) survive; custom/merchant names do not.
            words.findAll(value.lowercase()).map { it.value }.toList()
                .takeIf { it.isNotEmpty() && it.all { token -> token in vocabulary } } != null -> value
            else -> "[private]"
        }
        else -> value
    }
}
