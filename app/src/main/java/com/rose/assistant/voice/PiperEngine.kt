package com.rose.assistant.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.getOfflineTtsConfig
import com.rose.assistant.CrashLog
import java.io.File

/**
 * Живой голос Rose: Piper Ирина на sherpa-onnx, полностью на телефоне.
 * Синтез и воспроизведение блокирующие, вызывать с IO-диспетчера.
 *
 * Любая ошибка возвращается строкой, а не бросается: озвучка не должна
 * ронять разговор, вызывающая сторона переключится на системный голос.
 */
object PiperEngine {

    const val MODEL_FILE = "ru_RU-irina-medium.onnx"

    /**
     * Аварийный выключатель живого голоса. 07.12 включён обратно: причиной
     * вылета был JNI-колбэк, которого не находил Android, а синтез теперь
     * работает без колбэка (generateWithConfig + проигрывание из буфера).
     */
    const val TEMPORARILY_DISABLED = false

    @Volatile private var tts: OfflineTts? = null
    @Volatile private var phonemizerReady = false
    @Volatile private var stopRequested = false
    @Volatile private var currentTrack: AudioTrack? = null

    fun modelDir(context: Context): File = File(context.filesDir, VoiceFiles.PIPER_DIR)

    fun isInstalled(context: Context): Boolean =
        File(modelDir(context), MODEL_FILE).exists()

    /** null если движок готов, иначе человеческая причина. */
    @Synchronized
    fun ensureLoaded(context: Context): String? {
        tts?.let { return null }
        if (!isInstalled(context)) return "голос не скачан"
        return try {
            if (!phonemizerReady) {
                CrashLog.write("piper", "init phonemizer")
                val code = piperPhonemizeInitialize(context.applicationContext)
                // espeak при успехе возвращает частоту дискретизации (22050),
                // ошибка это только отрицательное значение.
                if (code < 0) return "фонемизатор не поднялся, код $code"
                phonemizerReady = true
            }
            CrashLog.write("piper", "init model")
            val engine = OfflineTts(
                config = getOfflineTtsConfig(
                    modelDir = modelDir(context).absolutePath,
                    modelName = MODEL_FILE,
                    numThreads = 2,
                ),
            )
            tts = engine
            CrashLog.write("piper", "model ready, sr=${engine.sampleRate()}")
            null
        } catch (t: Throwable) {
            CrashLog.write("piper", "init failed: $t")
            tts = null
            phonemizerReady = false
            "движок не поднялся: ${t.javaClass.simpleName}: ${t.message}"
        }
    }

    /**
     * Говорит текст живым голосом. Возвращает null при успехе,
     * иначе причину, чтобы Voice переключился на системный голос.
     */
    fun speak(context: Context, text: String, rate: Float, onDone: () -> Unit): String? {
        stopRequested = false
        val loadError = ensureLoaded(context)
        if (loadError != null) {
            onDone()
            return loadError
        }
        val engine = tts
        if (engine == null) {
            onDone()
            return "движок пропал"
        }
        var track: AudioTrack? = null
        var error: String? = null
        try {
            val voice = engine.lang().ifBlank { "ru" }
            CrashLog.write("piper", "phonemize start, voice=$voice")
            val phonemized = piperPhonemizeText(clean(text), voice)
            if (phonemized == null) {
                error = "фонемизатор вернул пустоту"
            } else {
                val codepoints = try {
                    Array(phonemized.numSentences) { index -> phonemized.getPhonemes(index) }
                } finally {
                    phonemized.close()
                }
                CrashLog.write("piper", "phonemes ready, sentences=${codepoints.size}")

                // Синтез одним куском, без колбэка: меньше слоёв JNI (колбэк в
                // JNI ищется рефлексией по сигнатуре, и стеклянная лямбда Kotlin
                // может не совпасть), а голос всё равно появляется через пару
                // секунд после ответа. 07.12: первый синтез на 2.0.3 всё равно
                // роняет процесс, пока TEMPORARILY_DISABLED.
                val generated = engine.generateWithConfig(
                    text = "",
                    config = GenerationConfig(speed = rate, phonemeCodepoints = codepoints),
                )
                val samples = generated.samples
                CrashLog.write(
                    "piper",
                    "generated, samples=${samples.size}, sr=${generated.sampleRate}",
                )
                if (samples.isNotEmpty() && !stopRequested) {
                    val sampleRate = generated.sampleRate
                    val minBuffer = AudioTrack.getMinBufferSize(
                        sampleRate,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_FLOAT,
                    )
                    val buffer = if (minBuffer > 0) minBuffer * 2 else 32768

                    val attributes = AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                    val format = AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setSampleRate(sampleRate)
                        .build()

                    val player = AudioTrack(
                        attributes,
                        format,
                        buffer,
                        AudioTrack.MODE_STREAM,
                        AudioManager.AUDIO_SESSION_ID_GENERATE,
                    )
                    track = player
                    currentTrack = player
                    player.play()
                    CrashLog.write("piper", "playback start, sr=$sampleRate")

                    var offset = 0
                    val block = (buffer / 4).coerceAtLeast(1024)
                    while (offset < samples.size && !stopRequested) {
                        val count = minOf(block, samples.size - offset)
                        val written = player.write(
                            samples,
                            offset,
                            count,
                            AudioTrack.WRITE_BLOCKING,
                        )
                        if (written <= 0) break
                        offset += written
                    }

                    // Ждём, пока доиграет то, что уже в буфере.
                    val deadline = System.currentTimeMillis() + 20_000
                    while (!stopRequested &&
                        player.playbackHeadPosition < samples.size &&
                        System.currentTimeMillis() < deadline
                    ) {
                        Thread.sleep(40)
                    }
                    CrashLog.write("piper", "playback done, frames=${samples.size}")
                }
            }
        } catch (t: Throwable) {
            CrashLog.write("piper", "speak failed: $t")
            error = "ошибка голоса: ${t.javaClass.simpleName}: ${t.message}"
        } finally {
            currentTrack = null
            try {
                track?.stop()
            } catch (_: Exception) {
            }
            try {
                track?.release()
            } catch (_: Exception) {
            }
            onDone()
        }
        return error
    }

    fun stop() {
        stopRequested = true
        try {
            currentTrack?.stop()
        } catch (_: Exception) {
        }
    }

    private fun clean(text: String): String =
        text
            .replace(Regex("[\\uD800-\\uDFFF]"), "")
            .replace(Regex("[`*_#>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
}
