package com.danilkinkin.buckwheat.agent.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelRecommendationTest {

    @Test
    fun eightGbClassDeviceRecommendsThe17bModel() {
        // Pixel 7a class: 8 GB nominal, ~7.x GB reported by ActivityManager.
        assertEquals(ModelCatalog.lfm3.id, DeviceSupport.recommendedModelId(8_000_000_000L))
        assertEquals(
            ModelCatalog.lfm3.id,
            DeviceSupport.recommendedModelId(DeviceSupport.EIGHT_GB_CLASS_MIN_RAM_BYTES),
        )
    }

    @Test
    fun belowEightGbClassKeepsThe08bBaseline() {
        assertEquals(
            ModelCatalog.qwen.id,
            DeviceSupport.recommendedModelId(DeviceSupport.EIGHT_GB_CLASS_MIN_RAM_BYTES - 1),
        )
        assertEquals(ModelCatalog.qwen.id, DeviceSupport.recommendedModelId(5_500_000_000L))
        assertEquals(ModelCatalog.qwen.id, DeviceSupport.recommendedModelId(0L))
    }

    @Test
    fun recommendationIsAlwaysACatalogEntry() {
        val catalogIds = ModelCatalog.all.map { it.id }.toSet()
        listOf(0L, 3_000_000_000L, 5_500_000_000L, 6_999_999_999L, 7_000_000_000L, 8_000_000_000L)
            .forEach { ram ->
                val model = DeviceSupport.recommendedModel(ram)
                assertTrue(model.id in catalogIds)
                assertEquals(model.id, DeviceSupport.recommendedModelId(ram))
            }
    }
}
