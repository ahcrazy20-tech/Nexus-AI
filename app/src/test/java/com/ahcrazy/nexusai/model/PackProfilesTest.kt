package com.ahcrazy.nexusai.model
import org.junit.Assert.*
import org.junit.Test
class PackProfilesTest {
    @Test fun catalogUniqueAndGrouped() {
        assertEquals(builtInPacks.size, builtInPacks.map { it.id }.distinct().size)
        assertEquals(2, accuracyOcrCatalog.size)
        assertTrue(accuracyOcrCatalog.all { packProfile(it).group == PackGroup.ACCURACY })
        assertTrue(verifiedCatalog.all { packProfile(it).ramEstimate!! > it.bytes })
    }
    @Test fun reserveAccountsForPartialAndExtraction() {
        val reserve = packProfile(qwenAsrPack).extractionReserve
        assertEquals(qwenAsrPack.bytes + reserve, remainingPackStorage(qwenAsrPack, 0, false, false))
        assertEquals(reserve, remainingPackStorage(qwenAsrPack, 0, true, false))
        assertEquals(0L, remainingPackStorage(qwenAsrPack, 0, true, true))
    }
}
