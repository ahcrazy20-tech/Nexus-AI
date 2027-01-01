package com.ahcrazy.nexusai.model

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork() = withContext(Dispatchers.IO) {
        val spec = try {
            ModelSpec(inputData.getString("id").orEmpty(), inputData.getString("name").orEmpty(),
                inputData.getString("url").orEmpty(), inputData.getString("sha").orEmpty(), inputData.getLong("bytes", 0))
        } catch (e: Exception) { return@withContext Result.failure(workDataOf("error" to "Invalid metadata")) }
        modelLocks.computeIfAbsent(spec.id) { Mutex() }.withLock {
            val checkContext = coroutineContext
            val files = ModelFiles(applicationContext)
            val part = files.partial(spec.id)
            val final = files.complete(spec)
            try {
                setForeground(notification(spec.name))
                if (final.exists()) {
                    if (final.length() == spec.bytes && sha256(final) { checkContext.ensureActive() }.equals(spec.sha256, true)) return@withContext Result.success()
                    return@withContext Result.failure(workDataOf("error" to "Existing ID has different content"))
                }
                if (part.length() > spec.bytes) part.delete()
                var offset = part.length()
                if (files.root.usableSpace < spec.bytes - offset) return@withContext Result.failure(workDataOf("error" to "Insufficient storage"))
                if (offset < spec.bytes) {
                    val connection = open(spec.url, offset)
                    try {
                        val code = connection.responseCode
                        if (code != 200 && code != 206) throw IOException("HTTP $code")
                        if (code == 206) {
                            val start = connection.getHeaderField("Content-Range")?.substringAfter("bytes ", "")?.substringBefore("-")?.toLongOrNull()
                            if (start != offset) throw IOException("Unexpected range")
                        } else offset = 0
                        connection.inputStream.buffered().use { input ->
                            FileOutputStream(part, code == 206 && offset > 0).buffered().use { output ->
                                val buffer = ByteArray(256 * 1024)
                                var reported = offset
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    offset += count
                                    if (offset > spec.bytes) throw IOException("Artifact larger than manifest")
                                    output.write(buffer, 0, count)
                                    if (offset - reported >= 4L * 1024 * 1024) {
                                        setProgress(workDataOf("downloaded" to offset, "total" to spec.bytes))
                                        reported = offset
                                    }
                                }
                            }
                        }
                    } finally { connection.disconnect() }
                }
                if (part.length() != spec.bytes) throw IOException("Incomplete file")
                setProgress(workDataOf("downloaded" to spec.bytes, "total" to spec.bytes, "verifying" to true))
                if (!sha256(part) { checkContext.ensureActive() }.equals(spec.sha256, true)) {
                    part.delete()
                    return@withContext Result.failure(workDataOf("error" to "SHA-256 mismatch; file rejected"))
                }
                checkContext.ensureActive()
                if (!part.renameTo(final)) throw IOException("Could not publish verified model")
                Result.success()
            } catch (e: IOException) {
                if (runAttemptCount < 4) Result.retry() else Result.failure(workDataOf("error" to (e.message ?: "Download failed")))
            } catch (e: SecurityException) {
                Result.failure(workDataOf("error" to "Download permission unavailable"))
            }
        }
    }
    companion object { private val modelLocks = ConcurrentHashMap<String, Mutex>() }
    private fun open(url: String, offset: Long): HttpURLConnection {
        var uri = URI(url)
        repeat(6) {
            if (uri.scheme != "https" || uri.userInfo != null || uri.host.isNullOrBlank()) throw IOException("Unsafe URL")
            val c = uri.toURL().openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 20000
            c.readTimeout = 30000
            c.setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0) c.setRequestProperty("Range", "bytes=$offset-")
            if (c.responseCode !in 300..399) return c
            val location = c.getHeaderField("Location")
            c.disconnect()
            if (location == null) throw IOException("Missing redirect")
            uri = uri.resolve(location)
            if (uri.scheme != "https" || uri.userInfo != null) throw IOException("Unsafe redirect")
        }
        throw IOException("Too many redirects")
    }
    private fun notification(name: String): ForegroundInfo {
        val channel = "model_download"
        val mgr = applicationContext.getSystemService(NotificationManager::class.java)
        mgr.createNotificationChannel(NotificationChannel(channel, "Model downloads", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(applicationContext, channel).setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Nexus AI").setContentText("Downloading / verifying $name").setOngoing(true).build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(id.hashCode(), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else ForegroundInfo(id.hashCode(), n)
    }
}
