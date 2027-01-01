package com.ahcrazy.nexusai.media

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class PcmWaveTest {
    @Test fun convertsStereo48kToMono16k() {
        val src = ByteBuffer.allocate(480 * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(480) { src.putShort(1000); src.putShort(3000) }
        src.flip()
        val p = PcmWave()
        p.accept(src, 2, 48000)
        assertEquals(160, p.samples)
        val wav = p.wav()
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals(320, ByteBuffer.wrap(wav,40,4).order(ByteOrder.LITTLE_ENDIAN).int)
        assertEquals(2000.toShort(), ByteBuffer.wrap(wav,44,2).order(ByteOrder.LITTLE_ENDIAN).short)
    }
    @Test fun respectsCapEvenWhenUpsampling() {
        val src = ByteBuffer.allocate(40).order(ByteOrder.LITTLE_ENDIAN)
        repeat(20) { src.putShort(10) }; src.flip()
        val p = PcmWave(10)
        p.accept(src, 1, 8000)
        assertEquals(10, p.samples)
        assertTrue(p.full)
    }
}
