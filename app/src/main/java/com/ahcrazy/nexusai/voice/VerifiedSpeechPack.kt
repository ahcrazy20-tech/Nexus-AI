package com.ahcrazy.nexusai.voice

import android.content.Context
import com.ahcrazy.nexusai.model.ModelSpec
import com.ahcrazy.nexusai.model.ModelFiles
import com.ahcrazy.nexusai.model.sha256
import kotlinx.coroutines.ensureActive
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import kotlin.coroutines.coroutineContext

/** Only unpack authenticated model archives into private storage, never arbitrary user archives. */
internal object VerifiedSpeechPack {
    fun relative(raw: String, archiveRoot: String): String? {
        val name = raw.removePrefix("./")
        require(!name.startsWith("/") && !name.contains('\\') && !name.contains('\u0000'))
        val parts = name.trimEnd('/').split('/')
        require(parts.none { it == ".." || it == "." || it.isEmpty() })
        return if (parts.first() == archiveRoot && parts.size >= 2) parts.drop(1).joinToString("/") else null
    }

    suspend fun prepare(context: Context, spec: ModelSpec, archiveRoot: String,
        maxBytes: Long, allowed: (String) -> Boolean, ready: (File) -> Boolean): File {
        val archive = ModelFiles(context).complete(spec)
        require(archive.isFile && archive.length() == spec.bytes) { "Download ${spec.name} in Models first" }
        val root = File(context.filesDir, "${spec.id}-runtime")
        val marker = File(root, ".archive-sha256")
        if (ready(root) && marker.isFile && marker.readText() == spec.sha256) return root
        val active = coroutineContext
        require(sha256(archive) { active.ensureActive() }.equals(spec.sha256, true)) { "Speech pack checksum mismatch" }
        require(context.filesDir.usableSpace > maxBytes) { "Not enough free storage to extract speech model" }
        val staging = File(context.filesDir, "${spec.id}-staging")
        staging.deleteRecursively()
        check(staging.mkdirs()) { "Cannot make model directory" }
        try {
            TarArchiveInputStream(BZip2CompressorInputStream(archive.inputStream().buffered())).use { tar ->
                var total = 0L
                var entries = 0
                while (true) {
                    active.ensureActive()
                    val entry = tar.nextTarEntry ?: break
                    require(++entries <= 4096) { "Too many speech archive entries" }
                    val relative = relative(entry.name, archiveRoot) ?: continue
                    if (!allowed(relative) || entry.isDirectory) continue
                    require(entry.isFile && !entry.isSymbolicLink && !entry.isLink && entry.size in 0..(maxBytes - total)) { "Unsafe speech archive entry" }
                    total += entry.size
                    val target = File(staging, relative)
                    require(target.canonicalPath.startsWith(staging.canonicalPath + File.separator))
                    target.parentFile?.mkdirs()
                    require(!target.exists()) { "Duplicate speech asset" }
                    target.outputStream().buffered().use { output ->
                        val buffer = ByteArray(256 * 1024)
                        var remaining = entry.size
                        while (remaining > 0) {
                            active.ensureActive()
                            val n = tar.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                            require(n > 0) { "Incomplete speech archive" }
                            output.write(buffer, 0, n)
                            remaining -= n
                        }
                    }
                }
            }
            check(ready(staging)) { "Speech pack lacks required model assets" }
            File(staging, ".archive-sha256").writeText(spec.sha256)
            root.deleteRecursively()
            check(staging.renameTo(root)) { "Cannot publish speech model" }
            return root
        } finally { staging.deleteRecursively() }
    }
}
