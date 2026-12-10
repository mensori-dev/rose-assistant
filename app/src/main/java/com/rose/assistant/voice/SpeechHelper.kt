package com.rose.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.rose.assistant.CrashLog

class SpeechHelper(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    /** Текст и уверенность 0..1: ниже порога считаем речь ненадёжной. */
    private val onResult: (String, Float) -> Unit,
    private val onError: (String) -> Unit,
    private val onFinished: () -> Unit,
    private val onLevel: (Float) -> Unit = {},
) {

    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    /** Крестик: распознанный текст не отдаём в поле ввода. */
    private var discarded = false

    fun start() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            CrashLog.write("speech", "recognizer not available")
            onError("На телефоне нечем распознавать речь. Проверь приложение Google.")
            return
        }
        if (recognizer == null) {
            recognizer = createRecognizer()
        }
        listening = true
        discarded = false
        CrashLog.write("speech", "start")
        recognizer?.startListening(recognizerIntent())
    }

    fun stop() {
        if (!listening) return
        recognizer?.stopListening()
    }

    /** Крестик на панели слушания: глушим распознаватель и выбрасываем текст. */
    fun cancel() {
        discarded = true
        listening = false
        runCatching { recognizer?.cancel() }
        onFinished()
    }

    fun destroy() {
        listening = false
        recognizer?.destroy()
        recognizer = null
    }

    private fun recognizerIntent(): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

    private fun createRecognizer(): SpeechRecognizer =
        SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {

                override fun onReadyForSpeech(params: Bundle?) = Unit

                override fun onBeginningOfSpeech() = Unit

                override fun onRmsChanged(rmsdB: Float) {
                    // rmsdB примерно от -2 до 10: переводим в 0..1 для анимации.
                    onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() = Unit

                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onPartialResults(partialResults: Bundle?) {
                    partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.let(onPartial)
                }

                override fun onResults(results: Bundle?) {
                    listening = false
                    if (discarded) {
                        discarded = false
                        return
                    }
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    CrashLog.write("speech", "result length=${text.length}")
                    if (text.isNotBlank()) {
                        // Google обычно даёт уверенность по первому варианту.
                        // Нет числа — считаем речь нормальной, чтобы не придираться зря.
                        val confidence = results
                            ?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                            ?.firstOrNull()
                            ?.coerceIn(0f, 1f)
                            ?: 1f
                        onResult(text, confidence)
                    } else {
                        onError("Не расслышала. Нажми микрофон и попробуй ещё.")
                    }
                    onFinished()
                }

                override fun onError(error: Int) {
                    listening = false
                    if (discarded) {
                        discarded = false
                        return
                    }
                    CrashLog.write("speech", "error $error")
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        -> onError("Не расслышала. Нажми микрофон и попробуй ещё.")

                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                            onError("Нет доступа к микрофону. Разреши его в настройках.")

                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        -> onError("Для распознавания нужен интернет, а связи нет.")

                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                            onError("Распознаватель занят, подожди секунду.")

                        SpeechRecognizer.ERROR_CLIENT -> Unit

                        else -> onError("Не получилось распознать речь (код $error).")
                    }
                    onFinished()
                }
            })
        }
}
