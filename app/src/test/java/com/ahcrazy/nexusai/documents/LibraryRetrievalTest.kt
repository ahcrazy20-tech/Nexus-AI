package com.ahcrazy.nexusai.documents

import org.junit.Assert.*
import org.junit.Test

class LibraryRetrievalTest {
    @Test fun ranksRelevantSavedDocumentAndNormalizesArabic() {
        val docs = listOf(1L to DocumentText("Unrelated", "خطة تدريب كرة القدم"),
            2L to DocumentText("Inventory", "الأَسلاك النحاس والمخزون في المصنع"))
        val hits = LibraryRetrieval.search(docs, "الاسلاك النحاس")
        assertEquals(2L, hits.first().documentId)
        assertTrue(LibraryRetrieval.prompt("السؤال", hits).contains("Inventory"))
    }
    @Test fun neverReturnsNoMatchAsSource() {
        val hits = LibraryRetrieval.search(listOf(1L to DocumentText("Notes", "apples and pears")), "volcano")
        assertTrue(hits.isEmpty())
        assertTrue(LibraryRetrieval.prompt("volcano", hits).contains("No saved excerpts"))
    }
    @Test fun boundsPromptAndPreservesEndMarker() {
        val docs = listOf(1L to DocumentText("A", "alpha ".repeat(3000)), 2L to DocumentText("B", "alpha ".repeat(3000)))
        val prompt = LibraryRetrieval.prompt("alpha ".repeat(500), LibraryRetrieval.search(docs, "alpha", 2))
        assertTrue(prompt.length <= 6000)
        assertTrue(prompt.endsWith("--- END SOURCES ---"))
    }
}
