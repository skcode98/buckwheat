package com.danilkinkin.buckwheat.agent.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun everyCatalogEntryIsSelectableByIdAndSize() {
        listOf(ModelCatalog.qwen, ModelCatalog.gemma, ModelCatalog.qwen25, ModelCatalog.lfm3)
            .forEach { model ->
                assertTrue(model in ModelCatalog.all)
                assertEquals(model, ModelCatalog.byId(model.id))
                assertEquals(model, ModelCatalog.modelForSize(model.sizeBytes))
            }
        // Exact-size matching (SAF import) needs every size to identify one model.
        assertEquals(
            ModelCatalog.all.size,
            ModelCatalog.all.map { it.sizeBytes }.distinct().size,
        )
        assertEquals(
            ModelCatalog.all.size,
            ModelCatalog.all.map { it.fileName }.distinct().size,
        )
    }

    @Test
    fun unknownIdFallsBackToDefault() {
        assertEquals(ModelCatalog.default, ModelCatalog.byId("does-not-exist"))
    }
}
