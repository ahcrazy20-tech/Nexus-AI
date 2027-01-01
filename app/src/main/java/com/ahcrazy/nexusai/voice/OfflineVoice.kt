package com.ahcrazy.nexusai.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Only on-device recognition; no remote recognizer fallback. Call from main thread. */
class OfflineRecognizer(context: Context, private val onText: (String) -> Unit, private val onStatus: (String) -> Unit) : AutoCloseable {
    private val recognizer = if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
        SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else null
    fun start(language: String = "ar-SA") {
        val r = recognizer ?: return onStatus("On-device speech recognition is unavailable on this phone")
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = onStatus("Listening locally…")
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() = onStatus("Recognizing speech…")
            override fun onError(error: Int) = onStatus("Offline speech recognition error $error; check installed language")
            override fun onResults(results: Bundle?) {
                val result = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (result.isNullOrBlank()) onStatus("No speech recognized") else { onText(result); onStatus("Speech recognized locally") }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        })
    }
    override fun close() { recognizer?.cancel(); recognizer?.destroy() }
}

/** Refuses network-dependent voices; user may need an installed Arabic offline voice. */
class OfflineSpeaker(context: Context, private val onStatus: (String) -> Unit) : AutoCloseable {
    private var ready = false
    private var engine: TextToSpeech? = null
    init { engine = TextToSpeech(context.applicationContext) { status -> ready = status == TextToSpeech.SUCCESS } }
    fun speak(text: String, language: String = "ar") {
        val tts = engine
        if (!ready || tts == null) return onStatus("Offline speech engine not ready")
        val voice = tts.voices.orEmpty().filter { it.locale.language == language && !it.isNetworkConnectionRequired && !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            .maxByOrNull { it.quality } ?: return onStatus("No installed offline voice for $language")
        if (tts.setVoice(voice) != TextToSpeech.SUCCESS) return onStatus("Offline voice unavailable")
        val max = TextToSpeech.getMaxSpeechInputLength()
        text.chunked(max.coerceAtMost(3500)).forEachIndexed { i, part ->
            if (tts.speak(part, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "nexus-$i") == TextToSpeech.ERROR) {
                onStatus("Speech playback failed"); return
            }
        }
        onStatus("Speaking with installed offline voice")
    }
    fun stop() { engine?.stop() }
    override fun close() { engine?.stop(); engine?.shutdown(); engine = null; ready = false }
}
