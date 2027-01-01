package com.ahcrazy.nexusai.chat

import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import kotlin.coroutines.coroutineContext

object GgufNative {
    init { System.loadLibrary("nexus_llama") }
    interface Callback {
        fun onToken(bytes: ByteArray): Boolean
        fun isActive(): Boolean
    }
    private external fun generateNative(path: ByteArray, roles: Array<ByteArray>, contents: Array<ByteArray>,
                                        callback: Callback, maxTokens: Int)

    suspend fun generate(path: String, history: List<ChatTurn>, prompt: String, onText: suspend (String) -> Unit) {
        val job = coroutineContext[Job]
        val messages = history.takeLast(12).flatMap { listOf("user" to it.user, "assistant" to it.answer) } + ("user" to prompt)
        val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE)
        var pending = ByteArray(0)
        generateNative(path.toByteArray(), messages.map { it.first.toByteArray() }.toTypedArray(),
            messages.map { it.second.toByteArray() }.toTypedArray(), object : Callback {
                override fun isActive() = job?.isActive != false
                override fun onToken(bytes: ByteArray): Boolean {
                    if (!isActive()) return false
                    val input = ByteBuffer.wrap(pending + bytes)
                    val output = CharBuffer.allocate((pending.size + bytes.size) * 2 + 4)
                    decoder.decode(input, output, false)
                    pending = ByteArray(input.remaining()).also { input.get(it) }
                    output.flip()
                    val text = output.toString()
                    if (text.isNotEmpty()) runBlocking { if (isActive()) onText(text) }
                    return isActive()
                }
            }, 768)
        if (job?.isActive != false && pending.isNotEmpty()) onText(String(pending, Charsets.UTF_8))
    }
}
