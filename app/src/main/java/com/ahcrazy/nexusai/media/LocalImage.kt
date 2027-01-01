package com.ahcrazy.nexusai.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import com.ahcrazy.nexusai.documents.readBounded
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LocalImage(val name: String, val jpeg: ByteArray)

object LocalImageReader {
    suspend fun load(context: Context, uri: Uri): LocalImage = withContext(Dispatchers.IO) {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "Image"
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBounded(24 * 1024 * 1024) }
            ?: error("Cannot open image")
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(raw))) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            require(w > 0 && h > 0 && w.toLong() * h <= 100_000_000L) { "Image dimensions too large" }
            val scale = minOf(1.0, 1280.0 / maxOf(w,h))
            decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        try {
            val output = ByteArrayOutputStream()
            require(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)) { "Image decoding failed" }
            LocalImage(name, output.toByteArray())
        } finally { bitmap.recycle() }
    }
}
