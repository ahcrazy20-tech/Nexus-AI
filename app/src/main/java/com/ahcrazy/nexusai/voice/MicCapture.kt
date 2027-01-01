package com.ahcrazy.nexusai.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.ahcrazy.nexusai.media.LocalAudio
import com.ahcrazy.nexusai.media.PcmWave
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext

object MicCapture {
    @SuppressLint("MissingPermission")
    suspend fun record(context: Context, isRecording: () -> Boolean): LocalAudio = withContext(Dispatchers.IO) {
        require(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { "Microphone permission required" }
        val rate = 16000
        val minBytes = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        require(minBytes > 0) { "16 kHz microphone input unavailable" }
        val mic = AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(minBytes, 6400)).build()
        val pcm = PcmWave()
        try {
            require(mic.state == AudioRecord.STATE_INITIALIZED) { "Cannot initialize microphone" }
            val samples = ShortArray(320)
            val bytes = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            mic.startRecording()
            require(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Could not start recording" }
            val deadline = android.os.SystemClock.elapsedRealtime() + 32_000L
            while (isRecording() && !pcm.full && android.os.SystemClock.elapsedRealtime() < deadline) {
                coroutineContext.ensureActive()
                val n = mic.read(samples, 0, samples.size, AudioRecord.READ_BLOCKING)
                require(n >= 0) { "Microphone input failed ($n)" }
                bytes.clear()
                repeat(n) { bytes.putShort(samples[it]) }
                bytes.flip()
                pcm.accept(bytes, 1, rate)
            }
            require(pcm.samples >= 1600) { "Recording too short" }
            LocalAudio("Microphone recording", pcm.wav(), pcm.samples / 16000.0, pcm.full)
        } finally {
            runCatching { mic.stop() }
            mic.release()
        }
    }
}
