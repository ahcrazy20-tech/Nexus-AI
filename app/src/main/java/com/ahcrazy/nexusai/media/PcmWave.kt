package com.ahcrazy.nexusai.media

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Bounded 16 kHz mono, signed 16-bit WAV; simple rate conversion for speech input. */
internal class PcmWave(private val maxSamples: Int = 480_000) {
    private val payload = ByteArrayOutputStream()
    private var phase = 0L
    private var lastRate = 0
    val samples: Int get() = payload.size() / 2
    val full: Boolean get() = samples >= maxSamples
    fun accept(input: ByteBuffer, channels: Int, rate: Int) {
        require(channels in 1..8 && rate in 8000..192000) { "Unsupported PCM format" }
        if (rate != lastRate) { phase = 0; lastRate = rate }
        input.order(ByteOrder.LITTLE_ENDIAN)
        while (input.remaining() >= channels * 2 && !full) {
            var sum = 0
            repeat(channels) { sum += input.short.toInt() }
            val mono = (sum / channels).coerceIn(-32768, 32767)
            phase += 16000L
            while (phase >= rate && !full) {
                payload.write(mono and 255); payload.write((mono shr 8) and 255)
                phase -= rate
            }
        }
    }
    fun wav(): ByteArray {
        require(samples > 0) { "No audio decoded" }
        val data = payload.toByteArray()
        val head = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        head.put("RIFF".toByteArray(Charsets.US_ASCII)).putInt(data.size + 36)
        head.put("WAVEfmt ".toByteArray(Charsets.US_ASCII)).putInt(16)
        head.putShort(1).putShort(1).putInt(16000).putInt(32000).putShort(2).putShort(16)
        head.put("data".toByteArray(Charsets.US_ASCII)).putInt(data.size)
        return head.array() + data
    }
}
