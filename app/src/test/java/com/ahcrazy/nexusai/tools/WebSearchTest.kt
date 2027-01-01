package com.ahcrazy.nexusai.tools
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
class WebSearchTest {
    @Test fun parsesProviderResultsAndRejectsUnsafeLinks() {
        val result = WebSearch.parseBrave(JSONObject("""{"web":{"results":[{"title":"Source","url":"https://example.org/page","description":"<b>Fact</b>"},{"title":"Bad","url":"javascript:alert(1)","description":"Ignore"}]}}"""))
        assertEquals(1, result.size)
        assertEquals("Fact", result.first().excerpt)
        assertTrue(WebSearch.ground("Question?", result, SearchProvider.BRAVE).contains("[Web 1]"))
        assertFalse(WebSearch.safeUrl("https://user:password@example.org/"))
    }
    @Test fun normalizesReferenceSearch() {
        assertEquals("عدد سكان مصر", WebSearch.wikiQuery("ممكن تقولي عدد سكان مصر كام الآن؟"))
    }
    @Test fun parsesTavilyAndWiki() {
        assertEquals(1, WebSearch.parseTavily(JSONObject("""{"results":[{"title":"Example","url":"https://example.org","content":"Data"}]}""")).size)
        assertEquals(1, WebSearch.parseWiki(JSONObject("""{"query":{"pages":[{"title":"Example","fullurl":"https://en.wikipedia.org/wiki/Example","extract":"Data"}]}}""")).size)
    }
}
