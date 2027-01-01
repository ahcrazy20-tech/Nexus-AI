package com.ahcrazy.nexusai.chat

import android.app.ActivityManager
import android.content.Context
import com.ahcrazy.nexusai.model.ModelFiles
import com.ahcrazy.nexusai.model.ModelSpec
import com.ahcrazy.nexusai.model.ModelRouter
import com.ahcrazy.nexusai.model.sha256
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlin.coroutines.coroutineContext

data class ChatTurn(val user: String, val answer: String)

/** Every engine is closed before another turn can initialize a second heavy model. */
object LocalChat {
    private val engineGate = Mutex()

    suspend fun generate(
        context: Context, spec: ModelSpec, history: List<ChatTurn>, prompt: String,
        thinking: Boolean, onStatus: suspend (String) -> Unit, onText: suspend (String) -> Unit,
        imageBytes: ByteArray? = null, audioBytes: ByteArray? = null
    ) = engineGate.withLock {
        withContext(Dispatchers.IO) {
            val started = android.os.SystemClock.elapsedRealtime()
            val perf = PerformanceLog(context)
            val chosenThreads = perf.threads
            var firstTextMs = -1L
            var outputChars = 0
            val measuredText: suspend (String) -> Unit = { text ->
                if (text.isNotEmpty() && firstTextMs < 0) firstTextMs = android.os.SystemClock.elapsedRealtime() - started
                outputChars += text.length
                onText(text)
            }
            require(prompt.isNotBlank() && prompt.length <= 6000) { "Prompt must contain 1–6000 characters" }
            val gguf = spec.url.substringBefore('?').endsWith(".gguf")
            require(gguf || spec.url.substringBefore('?').endsWith(".litertlm")) { "Unsupported chat model format" }
            require(!gguf || (imageBytes == null && audioBytes == null)) { "Choose Gemma LiteRT for images or audio" }
            val model = ModelFiles(context).complete(spec)
            require(model.isFile && model.length() == spec.bytes) { "Download the model first" }
            val am = context.getSystemService(ActivityManager::class.java)
            val mem = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
            require(!mem.lowMemory && mem.availMem >= ModelRouter.requiredRam(spec, imageBytes != null || audioBytes != null)) {
                "Not enough available RAM. Close other apps or use a smaller model."
            }
            onStatus("Checking model integrity…")
            val checkContext = coroutineContext
            require(sha256(model) { checkContext.ensureActive() }.equals(spec.sha256, true)) { "Model checksum mismatch" }
            coroutineContext.ensureActive()
            onStatus("Loading local AI…")
            if (gguf) {
                onStatus("Generating with experimental Adreno OpenCL…")
                val native = GgufNative.generate(model.absolutePath, boundedHistory(history), prompt, chosenThreads, measuredText)
                coroutineContext.ensureActive()
                if (outputChars > 0) runCatching { perf.save(PerformanceRecord(spec.name, "llama.cpp OpenCL lab", chosenThreads, android.os.SystemClock.elapsedRealtime() - started, firstTextMs, outputChars, mem.availMem, native)) }
                return@withContext
            }
            val engine = Engine(EngineConfig(modelPath = model.absolutePath, backend = Backend.CPU(),
                visionBackend = if (imageBytes != null) Backend.CPU() else null,
                audioBackend = if (audioBytes != null) Backend.CPU() else null,
                maxNumTokens = 4096, maxNumImages = if (imageBytes != null) 1 else null, cacheDir = context.cacheDir.absolutePath))
            var chat: Conversation? = null
            try {
                engine.initialize()
                coroutineContext.ensureActive()
                val messages = boundedHistory(history).flatMap {
                    listOf(Message.user(it.user), Message.model(it.answer))
                }
                val conversation = engine.createConversation(ConversationConfig(
                    initialMessages = messages, automaticToolCalling = false, maxOutputToken = 768,
                    thinkingConfig = ThinkingConfig(enableThinking = thinking, thinkingTokenBudget = if (thinking) 512 else -1)
                ))
                chat = conversation
                onStatus("Generating offline…")
                var finish: String? = null
                val content = buildList<Content> {
                    imageBytes?.let { add(Content.ImageBytes(it)) }
                    audioBytes?.let { add(Content.AudioBytes(it)) }
                    add(Content.Text(prompt))
                }
                val message = Message.user(Contents.of(content))
                conversation.sendMessageStream(message).buffer(Channel.UNLIMITED).collect { chunk ->
                    if (chunk.toolCalls.isNotEmpty()) error("Local tools are not enabled")
                    val text = chunk.contents.toString()
                    if (text.isNotEmpty()) measuredText(text)
                    if (chunk.finishReason != null) finish = chunk.finishReason
                }
                if (outputChars > 0) runCatching { perf.save(PerformanceRecord(spec.name, "LiteRT CPU", 0, android.os.SystemClock.elapsedRealtime() - started, firstTextMs, outputChars, mem.availMem, null)) }
                if (finish == "max_tokens") onStatus("Context limit reached; start a new chat if needed.")
            } finally {
                // Cancel any native work before disposing the owning conversation and engine.
                try {
                    chat?.let {
                        runCatching { it.cancelProcess() }
                        it.close()
                    }
                } finally {
                    if (engine.isInitialized()) engine.close()
                }
            }
        }
    }

    /** A conservative character bound; runtime enforces the actual token limit. */
    internal fun boundedHistory(history: List<ChatTurn>): List<ChatTurn> {
        var chars = 0
        return history.asReversed().takeWhile {
            chars += it.user.length + it.answer.length
            chars <= 4000
        }.asReversed()
    }
}
