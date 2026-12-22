package com.danilkinkin.buckwheat.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MotionTest {
    @Test fun reduceMotionRemovesTimeButKeepsTheChange() {
        assertEquals(0, motionDuration(reduceMotion = true, standardMillis = 350))
        assertEquals(350, motionDuration(reduceMotion = false, standardMillis = 350))
    }

    @Test fun zeroAndNonPositiveDurationsAreLeftAlone() {
        assertEquals(0, motionDuration(reduceMotion = false, standardMillis = 0))
        assertEquals(0, motionDuration(reduceMotion = true, standardMillis = 0))
    }
}
