package com.danilkinkin.buckwheat.editor

import com.danilkinkin.buckwheat.data.entities.SpendText
import org.junit.Assert.assertEquals
import org.junit.Test

class SpendNoteTest {
    @Test fun splitsOnlyFirstSpacedDash() {
        assertEquals(SpendText("Petrol", "Highway - Bharat Gas"), SpendText.parse("Petrol - Highway - Bharat Gas", null, true))
        assertEquals(SpendText("take-away", ""), SpendText.parse("take-away", null, true))
    }

    @Test fun preservesLiteralTagAndExplicitNote() {
        val tag = "Petrol - Highway"
        assertEquals(SpendText(tag, ""), SpendText.parse(tag, null, false))
        assertEquals(SpendText(tag, "Receipt"), SpendText.parse(tag, "Receipt", true))
        assertEquals(SpendText(tag, ""), SpendText.parse(tag, "", true))
    }
}
