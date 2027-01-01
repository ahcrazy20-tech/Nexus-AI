package com.ahcrazy.nexusai.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

data class LocalAudio(val name: String, val wav: ByteArray, val seconds: Double, val clipLimited: Boolean)
data class LocalVideo(val name: String, val jpg: ByteArray, val seconds: Double, val frames: Int)

object LocalMediaReader {
    private fun name(context: Context, uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "Media"

    suspend fun audio(context: Context, uri: Uri): LocalAudio = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
            } ?: error("No audio track")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: error("Missing audio codec")
            val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else -1L
            val codec = MediaCodec.createDecoderByType(mime)
            decoder = codec
            format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            codec.configure(format, null, null, 0)
            codec.start()
            var inputDone = false
            var outputDone = false
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val pcm = PcmWave()
            val info = MediaCodec.BufferInfo()
            val deadline = SystemClock.elapsedRealtime() + 60_000L
            while (!outputDone && !pcm.full) {
                coroutineContext.ensureActive()
                require(SystemClock.elapsedRealtime() < deadline) { "Audio decoding timed out" }
                if (!inputDone) {
                    val index = codec.dequeueInputBuffer(10_000)
                    if (index >= 0) {
                        val buffer = codec.getInputBuffer(index) ?: error("Missing decoder buffer")
                        buffer.clear()
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(index, 0, size, extractor.sampleTime.coerceAtLeast(0), 0)
                            extractor.advance()
                        }
                    }
                }
                val index = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val out = codec.outputFormat
                        channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        val encoding = if (out.containsKey(MediaFormat.KEY_PCM_ENCODING)) out.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                        require(encoding == AudioFormat.ENCODING_PCM_16BIT) { "PCM encoding is not 16-bit" }
                    }
                    index >= 0 -> {
                        try {
                            val buf = codec.getOutputBuffer(index)
                            if (buf != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                buf.position(info.offset); buf.limit(info.offset + info.size)
                                pcm.accept(buf.slice(), channels, rate)
                            }
                            outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        } finally { codec.releaseOutputBuffer(index, false) }
                    }
                }
            }
            LocalAudio(name(context, uri), pcm.wav(), pcm.samples / 16000.0,
                duration > 30_000_000L || pcm.full && !outputDone)
        } finally {
            decoder?.let { runCatching { it.stop() }; runCatching { it.release() } }
            extractor.release()
        }
    }

    /** Four timestamped stills, not full temporal or audio analysis. */
    suspend fun video(context: Context, uri: Uri): LocalVideo = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        var sheet: Bitmap? = null
        try {
            retriever.setDataSource(context, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: error("Unknown video duration")
            require(duration > 0 && duration <= 24 * 60 * 60 * 1000L) { "Unsupported video duration" }
            val bitmap = Bitmap.createBitmap(1280, 800, Bitmap.Config.ARGB_8888)
            sheet = bitmap
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.BLACK)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.WHITE; textSize = 25f }
            var count = 0
            repeat(4) { i ->
                coroutineContext.ensureActive()
                val at = duration * (i * 2 + 1) / 8
                val frame = retriever.getScaledFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 640, 360)
                if (frame != null) {
                    try {
                        val x = (i % 2) * 640
                        val y = (i / 2) * 400
                        val scale = minOf(640.0 / frame.width, 360.0 / frame.height)
                        val w = (frame.width * scale).toInt().coerceAtLeast(1)
                        val h = (frame.height * scale).toInt().coerceAtLeast(1)
                        canvas.drawBitmap(frame, null, Rect(x + (640-w)/2, y, x + (640-w)/2+w, y+h), paint)
                        canvas.drawText("~${at / 1000}s", (x + 16).toFloat(), (y + 390).toFloat(), paint)
                        count++
                    } finally { frame.recycle() }
                }
            }
            require(count > 0) { "Could not decode video frames" }
            val out = ByteArrayOutputStream()
            require(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)) { "Video frame encoding failed" }
            LocalVideo(name(context, uri), out.toByteArray(), duration / 1000.0, count)
        } finally { sheet?.recycle(); retriever.release() }
    }
}
