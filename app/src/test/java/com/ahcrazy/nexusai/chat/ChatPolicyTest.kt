package com.ahcrazy.nexusai.chat

import com.ahcrazy.nexusai.model.verifiedCatalog
import org.junit.Assert.*
import org.junit.Test

class ChatPolicyTest {
    @Test fun historyRetainsOnlyRecentWholeTurns() {
        val large = ChatTurn("a".repeat(3000), "b".repeat(1000))
        val recent = ChatTurn("مرحبا", "أهلا")
        assertEquals(listOf(recent), LocalChat.boundedHistory(listOf(large, recent)))
    }

    @Test fun artifactsAreImmutableAndNotConflicting() {
        assertEquals(verifiedCatalog.size, verifiedCatalog.map { it.id }.distinct().size)
        for (model in verifiedCatalog) {
            assertTrue(Regex("/resolve/[a-f0-9]{40}/").containsMatchIn(model.url))
            assertTrue(model.sha256.matches(Regex("[a-f0-9]{64}")))
            assertTrue(model.bytes > 2_000_000_000L)
        }
    }
}
