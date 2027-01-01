package com.ahcrazy.nexusai.voice

import android.app.ActivityManager
import android.content.Context
import com.ahcrazy.nexusai.media.LocalAudio
import com.ahcrazy.nexusai.model.qwenAsrPack
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext

object QwenAsr {
    private const val archiveRoot = "sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25"
    private val graphNames = setOf("conv_frontend.onnx", "encoder.int8.onnx", "decoder.int8.onnx")

    internal fun safeAsset(raw: String): String? = VerifiedSpeechPack.relative(raw, archiveRoot)?.takeIf(::allowed)
    private fun allowed(relative: String) = relative in graphNames || relative in graphNames.map { "$it.data" } || relative.startsWith("tokenizer/")
    private fun ready(root: File): Boolean = graphNames.all { File(root, it).isFile && File(root, it).length() > 0L } &&
        listOf("vocab.json", "merges.txt", "tokenizer_config.json").all { File(root, "tokenizer/$it").isFile }
    private suspend fun prepare(context: Context) = VerifiedSpeechPack.prepare(context, qwenAsrPack, archiveRoot,
        2L * 1024 * 1024 * 1024, ::allowed, ::ready)

    internal fun samples(wav: ByteArray): FloatArray {
        require(wav.size in 46..960044 && (wav.size - 44) % 2 == 0)
        require(String(wav, 0, 4, Charsets.US_ASCII) == "RIFF" && String(wav, 36, 4, Charsets.US_ASCII) == "data")
        val b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        require(b.getInt(24) == 16000 && b.getShort(22).toInt() == 1 && b.getShort(34).toInt() == 16 && b.getInt(40) == wav.size - 44)
        b.position(44)
        return FloatArray((wav.size - 44) / 2) { b.short / 32768f }
    }

    suspend fun transcribe(context: Context, clip: LocalAudio): String = withContext(Dispatchers.IO) {
        val ram = ActivityManager.MemoryInfo().also(context.getSystemService(ActivityManager::class.java)::getMemoryInfo)
        require(!ram.lowMemory && ram.availMem >= 3L * 1024 * 1024 * 1024) { "Insufficient available RAM for Qwen3-ASR" }
        val root = prepare(context)
        coroutineContext.ensureActive()
        val config = OfflineRecognizerConfig(featConfig = FeatureConfig(sampleRate = 16000, featureDim = 128), modelConfig = OfflineModelConfig(
            qwen3Asr = OfflineQwen3AsrModelConfig(convFrontend = File(root, "conv_frontend.onnx").absolutePath,
                encoder = File(root, "encoder.int8.onnx").absolutePath, decoder = File(root, "decoder.int8.onnx").absolutePath,
                tokenizer = File(root, "tokenizer").absolutePath, maxNewTokens = 128), numThreads = 3))
        val recognizer = OfflineRecognizer(config = config)
        try {
            val stream = recognizer.createStream()
            try {
                stream.acceptWaveform(samples(clip.wav), 16000)
                recognizer.decode(stream)
                coroutineContext.ensureActive()
                recognizer.getResult(stream).text.trim().also { require(it.isNotEmpty()) { "No speech recognized" } }
            } finally { stream.release() }
        } finally { recognizer.release() }
    }
}
