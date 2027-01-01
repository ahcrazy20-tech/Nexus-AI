package com.ahcrazy.nexusai.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.ahcrazy.nexusai.model.arabicVoicePack
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

object NeuralArabicVoice {
    private const val rootName = "vits-piper-ar_JO-SA_miro_V2-high"
    private const val modelName = "ar_JO-SA_miro_V2-high.onnx"
    private fun allowed(path: String) = path == modelName || path == "tokens.txt" || path.startsWith("espeak-ng-data/")
    private fun ready(dir: File) = File(dir, modelName).isFile && File(dir, "tokens.txt").isFile &&
        File(dir, "espeak-ng-data/phondata").isFile
    private suspend fun play(samples: FloatArray, rate: Int) {
        require(samples.isNotEmpty() && rate in 8000..48000 && samples.size <= rate * 90) { "Speech output is empty or too long" }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size * 4).build()
        try {
            check(track.state == AudioTrack.STATE_INITIALIZED) { "Cannot initialize speech playback" }
            check(track.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING) == samples.size) { "Cannot buffer speech" }
            track.play()
            val deadline = android.os.SystemClock.elapsedRealtime() + samples.size * 1000L / rate + 5000L
            while (track.playbackHeadPosition < samples.size) {
                coroutineContext.ensureActive()
                check(android.os.SystemClock.elapsedRealtime() < deadline) { "Speech playback timed out" }
                delay(40)
            }
        } finally { runCatching { track.stop() }; track.release() }
    }

    suspend fun speak(context: Context, text: String) = withContext(Dispatchers.IO) {
        require(text.any { it in '\u0600'..'\u06FF' }) { "This neural voice is for Arabic text" }
        val root = VerifiedSpeechPack.prepare(context, arabicVoicePack, rootName, 256L * 1024 * 1024, ::allowed, ::ready)
        val engine = OfflineTts(config = OfflineTtsConfig(model = OfflineTtsModelConfig(vits = OfflineTtsVitsModelConfig(
            model = File(root, modelName).absolutePath, tokens = File(root, "tokens.txt").absolutePath,
            dataDir = File(root, "espeak-ng-data").absolutePath), numThreads = 2)))
        try {
            val active = coroutineContext
            val pieces = text.take(800).split(Regex("(?<=[.؟!؛\\n])\\s*")).flatMap { it.chunked(200) }.filter { it.isNotBlank() }
            for (piece in pieces) {
                active.ensureActive()
                val audio = engine.generateWithCallback(piece, sid = 0, speed = 1f) { if (active.isActive) 1 else 0 }
                active.ensureActive()
                play(audio.samples, audio.sampleRate)
            }
        } finally { engine.release() }
    }
}
