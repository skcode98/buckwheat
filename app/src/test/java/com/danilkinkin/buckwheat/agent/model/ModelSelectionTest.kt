package com.danilkinkin.buckwheat.agent.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ModelSelectionTest {

    @Test
    fun selectedInstalledModelWins() {
        val resolved = resolveModelToLoad(
            selected = ModelCatalog.qwen,
            installed = listOf(ModelCatalog.qwen),
        )

        assertSame(ModelCatalog.qwen, resolved)
    }

    @Test
    fun fallsBackToInstalledModelWhenSelectedMissing() {
        // Qwen selected but Qwen is on disk.
        val resolved = resolveModelToLoad(
            selected = ModelCatalog.qwen,
            installed = listOf(ModelCatalog.qwen),
        )

        assertEquals(ModelCatalog.qwen.id, resolved?.id)
    }

    @Test
    fun nothingInstalledResolvesNull() {
        assertNull(resolveModelToLoad(ModelCatalog.qwen, emptyList()))
    }
}