package com.danilkinkin.buckwheat.data.entities

data class SpendText(val tag: String, val note: String) {
    companion object {
        private val separator = Regex("""\s+[-–—]\s+""")

        // A null note denotes a legacy row or unsplit input. An explicitly empty
        // note keeps a literal tag intact even if the preference later changes.
        fun parse(tag: String, note: String?, split: Boolean): SpendText {
            val text = tag.trim()
            if (note != null || !split) return SpendText(text, note.orEmpty())
            val dash = separator.find(text) ?: return SpendText(text, "")
            return SpendText(text.substring(0, dash.range.first), text.substring(dash.range.last + 1))
        }
    }
}
