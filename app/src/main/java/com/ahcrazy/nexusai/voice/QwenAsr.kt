package com.ahcrazy.nexusai.voice

import android.app.ActivityManager
import android.content.Context
import com.ahcrazy.nexusai.media.LocalAudio
import com.ahcrazy.nexusai.model.ModelFiles
import com.ahcrazy.nexusai.model.qwenAsrPack
import com.ahcrazy.nexusai.model.sha256
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext

object QwenAsr {
    private const val archiveRoot = "sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25"
    private val graphNames = setOf("conv_frontend.onnx", "encoder.int8.onnx", "decoder.int8.onnx")

    internal fun safeAsset(raw: String): String? {
        val name = raw.removePrefix("./")
        require(!name.startsWith("/") && !name.contains('\\') && !name.contains('\u0000'))
        val parts = name.trimEnd('/').split('/')
        require(parts.none { it == ".." || it == "." || it.isEmpty() })
        if (parts.first() != archiveRoot || parts.size < 2) return null
        val relative = parts.drop(1).joinToString("/")
        return relative.takeIf { it in graphNames || it in graphNames.map { graph -> "$graph.data" } || it.startsWith("tokenizer/") }
    }

    private fun ready(root: File): Boolean = graphNames.all { File(root, it).isFile && File(root, it).length() > 0L } &&
        File(root, "tokenizer").isDirectory && File(root, "tokenizer").list()?.isNotEmpty() == true

    private suspend fun prepare(context: Context): File {
        val model = ModelFiles(context).complete(qwenAsrPack)
        require(model.isFile && model.length() == qwenAsrPack.bytes) { "Download Qwen3-ASR in Models first" }
        val root = File(context.filesDir, "qwen-asr-runtime")
        val marker = File(root, ".archive-sha256")
        if (ready(root) && marker.isFile && marker.readText() == qwenAsrPack.sha256) return root
        val active = coroutineContext
        require(sha256(model) { active.ensureActive() }.equals(qwenAsrPack.sha256, true)) { "ASR download integrity check failed" }
        require(context.filesDir.usableSpace > 2L * 1024 * 1024 * 1024) { "Free at least 2 GB for speech model extraction" }
        val staging = File(context.filesDir, "qwen-asr-staging")
        staging.deleteRecursively()
        check(staging.mkdirs()) { "Cannot make model directory" }
        try {
            TarArchiveInputStream(BZip2CompressorInputStream(model.inputStream().buffered())).use { tar ->
                var total = 0L
                var entries = 0
                while (true) {
                    active.ensureActive()
                    val entry = tar.nextTarEntry ?: break
                    require(++entries <= 4096) { "Too many ASR archive entries" }
                    require(!entry.isSymbolicLink && !entry.isLink) { "Unsafe ASR archive link" }
                    val relative = safeAsset(entry.name) ?: continue
                    if (entry.isDirectory) continue
                    require(entry.isFile && entry.size in 1..(2L * 1024 * 1024 * 1024 - total))
                    total += entry.size
                    val target = File(staging, relative)
                    require(target.canonicalPath.startsWith(staging.canonicalPath + File.separator))
                    target.parentFile?.mkdirs()
                    require(!target.exists()) { "Duplicate ASR asset" }
                    target.outputStream().buffered().use { output ->
                        val buffer = ByteArray(256 * 1024)
                        var remaining = entry.size
                        while (remaining > 0) {
                            active.ensureActive()
                            val n = tar.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                            require(n > 0) { "Incomplete ASR archive" }
                            output.write(buffer, 0, n)
                            remaining -= n
                        }
                    }
                }
            }
            check(ready(staging)) { "ASR pack lacks required model assets" }
            File(staging, ".archive-sha256").writeText(qwenAsrPack.sha256)
            root.deleteRecursively()
            check(staging.renameTo(root)) { "Cannot publish ASR model files" }
            return root
        } finally { staging.deleteRecursively() }
    }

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
        val config = OfflineRecognizerConfig(modelConfig = OfflineModelConfig(
            qwen3Asr = OfflineQwen3AsrModelConfig(convFrontend = File(root, "conv_frontend.onnx").absolutePath,
                encoder = File(root, "encoder.int8.onnx").absolutePath, decoder = File(root, "decoder.int8.onnx").absolutePath,
                tokenizer = File(root, "tokenizer").absolutePath, maxNewTokens = 256), numThreads = 3))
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
