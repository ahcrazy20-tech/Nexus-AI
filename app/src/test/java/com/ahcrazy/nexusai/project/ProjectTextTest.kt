package com.ahcrazy.nexusai.project

import org.junit.Assert.*
import org.junit.Test

class ProjectTextTest {
    @Test fun includesEverySourceAndBoundsLength() {
        val result = ProjectText.combine(listOf(SourceFile("Main.kt", "a".repeat(100000)), SourceFile("helper.py", "def helper(): pass")))
        assertTrue(result.text.contains("[File 1: Main.kt]"))
        assertTrue(result.text.contains("def helper(): pass"))
        assertTrue(result.truncated)
        assertTrue(result.text.length < 100000)
    }
    @Test fun refusesBinaryExtension() {
        assertFalse(ProjectText.supported("program.apk"))
        assertTrue(ProjectText.supported("build.gradle.kts"))
    }
}
