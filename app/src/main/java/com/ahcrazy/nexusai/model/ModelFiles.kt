package com.ahcrazy.nexusai.model

import android.content.Context
import java.io.File
import java.security.MessageDigest

class ModelFiles(context: Context) {
    val root = File(context.filesDir, "models").apply { mkdirs() }
    fun partial(id: String) = File(root, "${checked(id)}.partial")
    fun complete(spec: ModelSpec): File {
        val extension = spec.url.substringBefore('?').substringAfterLast('.', "").lowercase()
        val safeExtension = if (extension in setOf("litertlm", "gguf", "onnx", "task")) extension else "model"
        return File(root, "${checked(spec.id)}.$safeExtension")
    }
    private fun checked(id: String): String {
        require(id.matches(Regex("[a-zA-Z0-9_-]{1,80}")))
        return id
    }
}

fun sha256(file: File, check: () -> Unit = {}): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { stream ->
        val buffer = ByteArray(256 * 1024)
        while (true) {
            check()
            val n = stream.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
