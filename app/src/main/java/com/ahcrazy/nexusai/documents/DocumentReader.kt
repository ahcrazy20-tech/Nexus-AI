package com.ahcrazy.nexusai.documents

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

object DocumentReader {
    private const val MAX_FILE_BYTES = 32L * 1024 * 1024

    suspend fun load(context: Context, uri: Uri): DocumentText = withContext(Dispatchers.IO) {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: error("Could not identify file type")
        val file = File.createTempFile("nexus-doc-", ".tmp", context.cacheDir)
        try {
            var count = 0L
            val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open document")
            input.use { source ->
                file.outputStream().use { target ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = source.read(buffer)
                        if (n < 0) break
                        count += n
                        require(count <= MAX_FILE_BYTES) { "Document exceeds 32 MiB import limit" }
                        target.write(buffer, 0, n)
                    }
                }
            }
            when (name.substringAfterLast('.').lowercase()) {
                "pdf" -> pdf(file, name)
                "docx", "docm", "xlsx", "xlsm" -> OoxmlReader.read(file, name)
                "txt", "csv", "md", "json", "xml", "kt", "java", "py", "js", "html", "css", "sql", "vba", "bas" -> {
                    val result = TextLimit()
                    file.bufferedReader(Charsets.UTF_8).use { reader ->
                        val buf = CharArray(8192)
                        while (!result.truncated) {
                            val n = reader.read(buf)
                            if (n < 0) break
                            result.add(String(buf, 0, n))
                        }
                    }
                    result.result(name)
                }
                else -> error("Supported: PDF, DOCX, XLSX, text, CSV and source code files")
            }.also { require(it.text.isNotBlank()) { "No readable text found. Scanned PDFs require OCR." } }
        } finally { file.delete() }
    }

    private suspend fun pdf(file: File, name: String): DocumentText {
        if (Build.VERSION.SDK_INT < 35) error("PDF text extraction requires Android 15 or later")
        val out = TextLimit()
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = try { PdfRenderer(pfd) } catch (e: Exception) { pfd.close(); throw e }
        renderer.use {
            for (index in 0 until minOf(it.pageCount, 100)) {
                coroutineContext.ensureActive()
                if (out.truncated) break
                it.openPage(index).use { page ->
                    val text = page.textContents.joinToString("\n") { content -> content.text }
                    if (text.isNotBlank()) {
                        out.add("[Page ${index + 1}]\n")
                        out.add(text)
                        out.add("\n")
                    }
                }
            }
            val result = out.result(name)
            return result.copy(truncated = result.truncated || it.pageCount > 100)
        }
    }
}
