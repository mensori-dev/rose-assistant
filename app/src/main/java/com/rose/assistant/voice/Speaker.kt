package com.rose.assistant.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class Speaker(context: Context) {

    var onDone: (() -> Unit)? = null

    private var tts: TextToSpeech? = null
    private var ready = false
    private var failed = false
    private var pending: String? = null
    private var currentVoiceName: String = ""
    private var currentRate: Float = 1.0f
    private var currentPitch: Float = 1.0f

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            onDone?.invoke()
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            onDone?.invoke()
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            onDone?.invoke()
        }
    }

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            val engine = tts
            if (status == TextToSpeech.SUCCESS && engine != null) {
                ready = true
                failed = false
                engine.language = Locale.forLanguageTag("ru-RU")
                engine.setOnUtteranceProgressListener(progress)
                applyVoice(engine)
                engine.setSpeechRate(currentRate)
                engine.setPitch(currentPitch)
                pending?.let { text ->
                    pending = null
                    speak(text)
                }
            } else {
                // Голос недоступен: отпускаем вьюмодель, чтобы она не залипла в статусе "говорю".
                failed = true
                pending = null
                onDone?.invoke()
            }
        }
    }

    fun setVoiceName(name: String) {
        if (name == currentVoiceName) return
        currentVoiceName = name
        tts?.let(::applyVoice)
    }

    fun setRate(rate: Float) {
        val safe = rate.coerceIn(0.6f, 1.6f)
        if (safe == currentRate) return
        currentRate = safe
        tts?.setSpeechRate(safe)
    }

    fun setPitch(pitch: Float) {
        val safe = pitch.coerceIn(0.7f, 1.4f)
        if (safe == currentPitch) return
        currentPitch = safe
        tts?.setPitch(safe)
    }

    fun speak(text: String) {
        val clean = cleanForSpeech(text)
        if (clean.isBlank() || failed) {
            // Нечего произносить или движок умер: не оставляем статус «говорю» навсегда.
            onDone?.invoke()
            return
        }
        val engine = tts
        if (engine == null || !ready) {
            pending = clean
            return
        }
        engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "rose-${System.currentTimeMillis()}")
    }

    fun stop() {
        pending = null
        tts?.stop()
    }

    fun shutdown() {
        pending = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }

    private fun applyVoice(engine: TextToSpeech) {
        val voice = currentVoiceName
            .takeIf { it.isNotBlank() }
            ?.let { name -> engine.voices?.firstOrNull { it.name == name } }
        if (voice != null) {
            engine.voice = voice
        }
    }

    private fun cleanForSpeech(text: String): String =
        text
            .replace("**", "")
            .replace(Regex("[`*_#>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
}
