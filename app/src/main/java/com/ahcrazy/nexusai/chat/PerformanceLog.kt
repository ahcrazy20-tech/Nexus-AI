package com.ahcrazy.nexusai.chat

import android.content.Context
import org.json.JSONObject

data class PerformanceRecord(val model: String, val runtime: String, val threads: Int, val elapsedMs: Long,
    val firstTextMs: Long, val outputChars: Int, val availableRam: Long, val native: NativePerformance?)

class PerformanceLog(context: Context) {
    private val prefs = context.getSharedPreferences("nexus_performance", Context.MODE_PRIVATE)
    var threads: Int
        get() = prefs.getInt("threads", 4).coerceIn(1, 8)
        set(value) { prefs.edit().putInt("threads", value.coerceIn(1, 8)).apply() }

    fun save(record: PerformanceRecord) {
        val j = JSONObject().put("model", record.model).put("runtime", record.runtime).put("threads", record.threads)
            .put("elapsedMs", record.elapsedMs).put("firstTextMs", record.firstTextMs).put("chars", record.outputChars)
            .put("availableRam", record.availableRam)
        record.native?.let { j.put("tokens", it.generatedTokens).put("decodeMs", it.decodeMs).put("promptTokens", it.promptTokens).put("prefillMs", it.prefillMs) }
        prefs.edit().putString("last", j.toString()).apply()
    }

    fun latest(): PerformanceRecord? = runCatching {
        val j = JSONObject(prefs.getString("last", null) ?: return null)
        PerformanceRecord(j.getString("model"), j.getString("runtime"), j.getInt("threads"), j.getLong("elapsedMs"),
            j.getLong("firstTextMs"), j.getInt("chars"), j.getLong("availableRam"),
            if (j.has("tokens")) NativePerformance(j.getInt("tokens"), j.getLong("decodeMs"), j.getInt("promptTokens"), j.getLong("prefillMs")) else null)
    }.getOrNull()
}
