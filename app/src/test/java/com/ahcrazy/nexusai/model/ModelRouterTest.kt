package com.ahcrazy.nexusai.model

import org.junit.Assert.*
import org.junit.Test

class ModelRouterTest {
    private val small = verifiedCatalog.first()
    private val large = verifiedCatalog.last()
    @Test fun smallForSimpleTasks() {
        assertEquals(small, ModelRouter.choose(listOf(small, large), 8_000_000_000, false, false))
    }
    @Test fun largerForThinkingWhenFits() {
        assertEquals(large, ModelRouter.choose(listOf(small, large), 8_000_000_000, true, false))
    }
    @Test fun safeFallback() {
        assertEquals(small, ModelRouter.choose(listOf(small, large), ModelRouter.requiredRam(small, true), true, true))
        assertNull(ModelRouter.choose(listOf(small, large), 1_000_000_000, false, false))
    }
}
