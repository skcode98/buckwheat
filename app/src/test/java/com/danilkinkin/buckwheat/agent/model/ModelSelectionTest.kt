package com.danilkinkin.buckwheat.agent.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ModelSelectionTest {

    @Test
    fun selectedInstalledModelWins() {
        val resolved = resolveModelToLoad(
            selected = ModelCatalog.gemma,
            installed = listOf(ModelCatalog.qwen, ModelCatalog.gemma),
        )

        assertSame(ModelCatalog.gemma, resolved)
    }

    @Test
    fun fallsBackToInstalledModelWhenSelectedMissing() {
        // The reported case: Gemma selected (download failed 401) but Qwen is on disk.
        val resolved = resolveModelToLoad(
            selected = ModelCatalog.gemma,
            installed = listOf(ModelCatalog.qwen),
        )

        assertEquals(ModelCatalog.qwen.id, resolved?.id)
    }

    @Test
    fun nothingInstalledResolvesNull() {
        assertNull(resolveModelToLoad(ModelCatalog.gemma, emptyList()))
    }
}
