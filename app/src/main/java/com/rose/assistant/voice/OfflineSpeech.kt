package com.rose.assistant.voice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.rose.assistant.CrashLog
import java.io.File
import kotlin.math.sqrt

/**
 * Диктовка на своём движке: sherpa-onnx zipformer ru, офлайн, без Google.
 * Писков у неё нет по определению, а паузу «дай договорить» задаём сами:
 * две секунды тишины после речи, а не решение чужого приложения.
 * Одна реплика на нажатие: договорил или нажал стоп — текст ушёл в поле ввода.
 */
class OfflineSpeech(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onResult: (String) -> Unit,
    private val onLevel: (Float) -> Unit,
    private val onError: (String) -> Unit,
    private val onFinished: () -> Unit,
) {

    private val main = Handler(Looper.getMainLooper())

    @Volatile private var running = false
    @Volatile private var stopped = false
    /** Отмена: уже распознанное не отдаём, даже если оно успело накопиться. */
    @Volatile private var discarded = false
    @Volatile private var record: AudioRecord? = null

    fun start() {
        if (running) return
        if (!VoiceFiles.asrInstalled(context)) {
            main.post {
                onError("Модель распознавания не скачана. Настройки → «Распознавание».")
                onFinished()
            }
            return
        }
        running = true
        stopped = false
        discarded = false
        Thread({ loop() }, "rose-asr").start()
    }

    fun stop() {
        stopped = true
        try {
            record?.stop()
        } catch (_: Throwable) {
        }
    }

    /** Крестик на панели слушания: глушим микрофон и выбрасываем текст. */
    fun cancel() {
        discarded = true
        stop()
    }

    fun destroy() {
        stop()
    }

    private fun loop() {
        var rec: AudioRecord? = null
        var stream: OnlineStream? = null
        try {
            val recognizer = ensureRecognizer()
            if (recognizer == null) {
                main.post {
                    onError("Не поднялась модель распознавания.")
                    onFinished()
                }
                return
            }

            val minBuffer = AudioRecord.getMinBufferSize(
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(3200)

            val player = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuffer * 2,
            )
            rec = player
            if (player.state != AudioRecord.STATE_INITIALIZED) {
                main.post {
                    onError("Микрофон занят или недоступен.")
                    onFinished()
                }
                return
            }
            record = player
            player.startRecording()

            val s = recognizer.createStream()
            stream = s
            val buffer = ShortArray(1600)
            var lastText = ""

            while (running && !stopped) {
                val count = player.read(buffer, 0, buffer.size)
                if (count <= 0) continue

                var sum = 0.0
                val samples = FloatArray(count) { index ->
                    val value = buffer[index].toDouble()
                    sum += value * value
                    buffer[index] / 32768f
                }
                val rms = sqrt(sum / count)
                val level = (rms / 2500.0).toFloat().coerceIn(0f, 1f)
                main.post { onLevel(level) }

                s.acceptWaveform(samples, 16000)
                while (recognizer.isReady(s)) recognizer.decode(s)
                val text = recognizer.getResult(s).text
                if (text != lastText) {
                    lastText = text
                    main.post { onPartial(text) }
                }
                if (recognizer.isEndpoint(s)) {
                    val finalText = recognizer.getResult(s).text.trim()
                    if (finalText.isNotEmpty() && !discarded) {
                        // Без этой строки в логе не понять, промолчал человек
                        // или распознавание услышало и потеряло фразу.
                        CrashLog.write("asr", "result ${finalText.length}: ${finalText.take(200)}")
                        main.post { onResult(finalText) }
                    } else {
                        CrashLog.write("asr", "result empty (тишина)")
                    }
                    break
                }
            }

            if (stopped && !discarded) {
                // Нажал стоп: забираем то, что уже распознано.
                val finalText = recognizer.getResult(s).text.trim()
                if (finalText.isNotEmpty()) {
                    CrashLog.write("asr", "result ${finalText.length} (стоп): ${finalText.take(200)}")
                    main.post { onResult(finalText) }
                } else {
                    CrashLog.write("asr", "result empty (стоп)")
                }
            } else if (discarded) {
                CrashLog.write("asr", "отменено, текст выброшен")
            }
        } catch (t: Throwable) {
            CrashLog.write("asr", "loop failed: $t")
            main.post { onError("Распознавание сорвалось. Попробуй ещё раз.") }
        } finally {
            record = null
            running = false
            try {
                rec?.stop()
            } catch (_: Throwable) {
            }
            try {
                rec?.release()
            } catch (_: Throwable) {
            }
            try {
                stream?.release()
            } catch (_: Throwable) {
            }
            main.post {
                onLevel(0f)
                onFinished()
            }
        }
    }

    private fun ensureRecognizer(): OnlineRecognizer? {
        recognizer?.let { return it }
        val dir = VoiceFiles.asrDir(context)
        val config = OnlineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = File(dir, VoiceFiles.ASR_ENCODER).absolutePath,
                    decoder = File(dir, VoiceFiles.ASR_DECODER).absolutePath,
                    joiner = File(dir, VoiceFiles.ASR_JOINER).absolutePath,
                ),
                tokens = File(dir, "tokens.txt").absolutePath,
                numThreads = 2,
                modelType = "zipformer2",
            ),
            endpointConfig = EndpointConfig(
                // Пять секунд ждём, пока человек начнёт говорить.
                rule1 = EndpointRule(mustContainNonSilence = false, minTrailingSilence = 5.0f, minUtteranceLength = 0f),
                // После речи даём договорить: две секунды тишины и финализируем.
                rule2 = EndpointRule(mustContainNonSilence = true, minTrailingSilence = 2.0f, minUtteranceLength = 0f),
                rule3 = EndpointRule(mustContainNonSilence = false, minTrailingSilence = 0f, minUtteranceLength = 30f),
            ),
            enableEndpoint = true,
        )
        return try {
            OnlineRecognizer(config = config).also {
                recognizer = it
                CrashLog.write("asr", "recognizer ready")
            }
        } catch (t: Throwable) {
            CrashLog.write("asr", "init failed: $t")
            null
        }
    }

    private companion object {
        /** Модель грузится не мгновенно: держим её на процесс, а не на экран. */
        @Volatile private var recognizer: OnlineRecognizer? = null
    }
}
