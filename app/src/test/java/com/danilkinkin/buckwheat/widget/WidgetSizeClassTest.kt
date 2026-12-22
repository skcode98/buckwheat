package com.danilkinkin.buckwheat.widget

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetSizeClassTest {

    @Test
    fun canonicalSizesMapToExpectedBuckets() {
        assertEquals(WidgetSizeClass.TINY, widgetSizeClass(DpSize(70.dp, 70.dp)))
        assertEquals(WidgetSizeClass.PILL, widgetSizeClass(DpSize(150.dp, 70.dp)))
        assertEquals(WidgetSizeClass.WIDE_PILL, widgetSizeClass(DpSize(320.dp, 70.dp)))
        assertEquals(WidgetSizeClass.CARD, widgetSizeClass(DpSize(150.dp, 150.dp)))
        assertEquals(WidgetSizeClass.WIDE_CARD, widgetSizeClass(DpSize(320.dp, 150.dp)))
        assertEquals(WidgetSizeClass.DASHBOARD, widgetSizeClass(DpSize(320.dp, 320.dp)))
    }

    @Test
    fun tallNarrowSizeIsDashboardNotCard() {
        assertEquals(WidgetSizeClass.DASHBOARD, widgetSizeClass(DpSize(150.dp, 320.dp)))
    }

    @Test
    fun inBetweenLauncherSizesStayInTheRightRow() {
        assertEquals(WidgetSizeClass.PILL, widgetSizeClass(DpSize(110.dp, 80.dp)))
        assertEquals(WidgetSizeClass.WIDE_PILL, widgetSizeClass(DpSize(330.dp, 110.dp)))
        assertEquals(WidgetSizeClass.CARD, widgetSizeClass(DpSize(170.dp, 170.dp)))
        assertEquals(WidgetSizeClass.WIDE_CARD, widgetSizeClass(DpSize(350.dp, 190.dp)))
    }

    @Test
    fun classFlagsDescribeLayoutCapabilities() {
        assertTrue(WidgetSizeClass.WIDE_PILL.isPill)
        assertFalse(WidgetSizeClass.PILL.isWide)
        assertTrue(WidgetSizeClass.DASHBOARD.isWide)
        assertTrue(WidgetSizeClass.DASHBOARD.isTall)
        assertFalse(WidgetSizeClass.PILL.isTall)
    }
}
