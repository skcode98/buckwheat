package com.danilkinkin.buckwheat.agent.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelCatalogForSizeTest {

    @Test
    fun exactSizeMatchesCatalogModel() {
        val qwen = ModelCatalog.default
        assertEquals(qwen, ModelCatalog.modelForSize(qwen.sizeBytes))
    }

    @Test
    fun unknownSizeReturnsNull() {
        assertNull(ModelCatalog.modelForSize(12345L))
        assertNull(ModelCatalog.modelForSize(-1L))
    }
}
