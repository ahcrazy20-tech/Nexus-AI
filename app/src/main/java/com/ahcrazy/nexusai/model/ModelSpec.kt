package com.ahcrazy.nexusai.model

import java.net.URI

/** Verified metadata must refer to the exact immutable artifact, never simply a model family. */
data class ModelSpec(val id: String, val name: String, val url: String, val sha256: String, val bytes: Long) {
    init {
        require(id.matches(Regex("[a-zA-Z0-9_-]{1,80}"))) { "Invalid model ID" }
        require(name.isNotBlank() && name.length <= 160) { "Invalid model name" }
        val uri = URI(url)
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null && uri.fragment == null) { "HTTPS model URL required" }
        require(sha256.matches(Regex("[a-fA-F0-9]{64}"))) { "Exact SHA-256 required" }
        require(bytes > 0) { "Exact size in bytes required" }
    }
}
enum class RuntimeKind { GGUF, LITERT, ONNX }
data class Candidate(val name: String, val purpose: String, val runtime: RuntimeKind)
val plannedModels = listOf(
    Candidate("Gemma 4 E2B", "Fast conversation", RuntimeKind.LITERT),
    Candidate("Gemma 4 E4B", "General and visual analysis", RuntimeKind.LITERT),
    Candidate("Qwen 3.5 4B", "General tasks", RuntimeKind.GGUF),
    Candidate("Qwen 3.5 9B", "Reasoning", RuntimeKind.GGUF),
    Candidate("Gemma 4 12B", "Advanced tasks", RuntimeKind.LITERT),
    Candidate("Qwen3-ASR 0.6B", "Speech recognition", RuntimeKind.ONNX)
)
