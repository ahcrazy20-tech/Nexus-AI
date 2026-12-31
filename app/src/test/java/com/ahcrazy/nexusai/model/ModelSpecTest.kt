package com.ahcrazy.nexusai.model

import org.junit.Test
import org.junit.Assert.*
import java.io.File

class ModelSpecTest {
    private val digest = "a".repeat(64)
    @Test fun validManifest() {
        assertEquals(5L, ModelSpec("test", "Test", "https://example.org/model", digest, 5).bytes)
    }
    @Test fun rejectsHttp() {
        assertThrows(IllegalArgumentException::class.java) { ModelSpec("test", "Test", "http://example.org/model", digest, 5) }
    }
    @Test fun rejectsTraversal() {
        assertThrows(IllegalArgumentException::class.java) { ModelSpec("../test", "Test", "https://example.org/model", digest, 5) }
    }
    @Test fun rejectsMissingHash() {
        assertThrows(IllegalArgumentException::class.java) { ModelSpec("test", "Test", "https://example.org/model", "", 5) }
    }
    @Test fun knownDigest() {
        val f = File.createTempFile("nexus", ".test")
        try { f.writeText("abc"); assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256(f)) }
        finally { f.delete() }
    }
}
