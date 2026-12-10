package com.rose.assistant.voice

import android.content.Context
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
import java.util.concurrent.locks.ReentrantLock

/**
 * Русская модель распознавания одна на процесс: диктовка и проверка слова
 * «Роза» не должны грузить две копии по 28 МБ и мешать друг другу.
 *
 * Модель не потокобезопасна для одновременного декодирования, поэтому все
 * работы с ней идут под одним замком. Проверка слова использует [tryLock]:
 * если человек как раз диктует, проверку лучше пропустить, чем задержать
 * его речь.
 */
object AsrEngine {

    private val lock = ReentrantLock()

    @Volatile
    private var recognizer: OnlineRecognizer? = null

    /** Модель распознавания. Грузится один раз и живёт на процесс. */
    fun recognizer(context: Context): OnlineRecognizer? {
        recognizer?.let { return it }
        return synchronized(this) {
            recognizer?.let { return it }
            val dir = VoiceFiles.asrDir(context)
            if (!File(dir, VoiceFiles.ASR_ENCODER).exists()) return null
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
                    rule1 = EndpointRule(
                        mustContainNonSilence = false,
                        minTrailingSilence = 5.0f,
                        minUtteranceLength = 0f,
                    ),
                    // После речи даём договорить: две секунды тишины и финализируем.
                    rule2 = EndpointRule(
                        mustContainNonSilence = true,
                        minTrailingSilence = 2.0f,
                        minUtteranceLength = 0f,
                    ),
                    rule3 = EndpointRule(
                        mustContainNonSilence = false,
                        minTrailingSilence = 0f,
                        minUtteranceLength = 30f,
                    ),
                ),
                enableEndpoint = true,
            )
            val fresh = try {
                OnlineRecognizer(config = config)
            } catch (t: Throwable) {
                CrashLog.write("asr", "init failed: $t")
                return null
            }
            CrashLog.write("asr", "recognizer ready")
            recognizer = fresh
            fresh
        }
    }

    /** Диктовка держит замок на всю фразу, чтобы проверка слова не влезла. */
    fun lock() = lock.lock()

    fun unlock() = lock.unlock()

    /**
     * Распознать готовый кусок звука. null значит «занято» или «модель не
     * поднялась»: проверка слова просто пропускает этот раз.
     */
    fun transcribe(context: Context, samples: FloatArray, sampleRate: Int = 16000): String? {
        val rec = recognizer(context) ?: return null
        if (!lock.tryLock()) return null
        var stream: OnlineStream? = null
        return try {
            val fresh = rec.createStream()
            stream = fresh
            fresh.acceptWaveform(samples, sampleRate)
            while (rec.isReady(fresh)) rec.decode(fresh)
            rec.getResult(fresh).text.trim()
        } catch (t: Throwable) {
            CrashLog.write("asr", "transcribe failed: $t")
            null
        } finally {
            try {
                stream?.release()
            } catch (_: Throwable) {
            }
            lock.unlock()
        }
    }
}
