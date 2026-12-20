package com.danilkinkin.buckwheat.analytics.categoriesChart

import androidx.compose.ui.graphics.Color
import com.danilkinkin.buckwheat.util.HarmonizedColorPalette
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DonutChartTest {
    private fun usage(amount: String) = TagUsage(name = "x", amount = BigDecimal(amount))

    private val neutral = HarmonizedColorPalette(
        main = Color(0xFF5D5F5E),
        onMain = Color.White,
        container = Color(0xFFE0E0E0),
        onContainer = Color.Black,
        surface = Color.White,
        onSurface = Color.Black,
        surfaceVariant = Color(0xFFEEEEEE),
        onSurfaceVariant = Color.DarkGray,
    )

    @Test
    fun emptyItemsProduceNoSlices() {
        assertEquals(emptyList<Float>(), donutItemAngles(emptyList()))
    }

    @Test
    fun zeroTotalFallsBackToEqualSlices() {
        val angles = donutItemAngles(List(4) { usage("0") })
        assertEquals(4, angles.size)
        angles.forEach { assertEquals(90f, it, 0.001f) }
    }

    @Test
    fun roomScaleZeroTotalAlsoFallsBackToEqualSlices() {
        // Room reads BigDecimal with scale 2: equals(ZERO) is false, signum is 0.
        val angles = donutItemAngles(List(4) { usage("0.00") })
        assertEquals(4, angles.size)
        angles.forEach { assertEquals(90f, it, 0.001f) }
    }

    @Test
    fun cancellingNegativeTotalDoesNotProduceNegativeSweeps() {
        val angles = donutItemAngles(listOf(usage("100.00"), usage("-100.00"), usage("50.00")))
        assertTrue(angles.all { it >= 0f })
    }

    @Test
    fun singleItemGetsFullCircle() {
        assertEquals(listOf(360f), donutItemAngles(listOf(usage("100"))))
    }

    @Test
    fun proportionateSlicesSumToFullCircle() {
        val angles = donutItemAngles(listOf(usage("25"), usage("75")))
        assertEquals(90f, angles[0], 0.001f)
        assertEquals(270f, angles[1], 0.001f)
    }

    @Test
    fun tinySlicesGetPaddedAndLargeOnesRedistribute() {
        val angles = donutItemAngles(listOf(usage("1"), usage("99")))
        assertEquals(28f, angles[0], 0.001f)
        assertEquals(332f, angles[1], 0.001f)
    }

    @Test
    fun fiveOrFewerSlicesAreLeftUngrouped() {
        val items = listOf(usage("100"), usage("50"), usage("25"))
        assertEquals(
            items,
            groupDonutSlices(items, restLabel = "Everything else", restColor = neutral),
        )
    }

    @Test
    fun overflowIsSummedIntoOneNeutralEverythingElseSlice() {
        val items = listOf("100", "90", "80", "70", "60", "40", "30").map { usage(it) }

        val grouped = groupDonutSlices(items, restLabel = "Everything else", restColor = neutral)

        assertEquals(6, grouped.size)
        assertEquals(items.take(5), grouped.take(5))
        val rest = grouped.last()
        assertEquals("Everything else", rest.name)
        assertEquals(BigDecimal("70"), rest.amount)
        assertEquals(neutral, rest.color)
        assertTrue(rest.isSpecial)
    }

    @Test
    fun untaggedBucketMovesBehindRealTagsBeforeGrouping() {
        val untagged = TagUsage(
            name = "Without tag",
            amount = BigDecimal("95"),
            isSpecial = true,
        )
        val items = listOf(
            usage("100"), untagged, usage("80"), usage("70"), usage("60"), usage("50"),
        )

        val grouped = groupDonutSlices(items, restLabel = "Everything else", restColor = neutral)

        assertEquals(6, grouped.size)
        assertEquals(
            listOf("100", "80", "70", "60", "50"),
            grouped.take(5).map { it.amount.toPlainString() },
        )
        assertEquals(BigDecimal("95"), grouped.last().amount)
    }
}
