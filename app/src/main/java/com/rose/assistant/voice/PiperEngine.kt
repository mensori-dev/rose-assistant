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
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import com.k2fsa.sherpa.onnx.getOfflineTtsConfig
import com.rose.assistant.CrashLog
import java.io.File

/** Офлайн-голоса, которые Rose умеет держать на телефоне. */
enum class PiperVoice(val dirName: String, val modelFile: String, val title: String) {
    IRINA(VoiceFiles.PIPER_DIR, VoiceFiles.PIPER_MODEL, "Ирина"),
    SUPERTONIC(VoiceFiles.SUPERTONIC_DIR, "tts.json", "Supertonic"),
    ;

    companion object {
        fun of(mode: String): PiperVoice =
            if (mode == VoiceFiles.VOICE_SUPERTONIC) SUPERTONIC else IRINA
    }
}

/**
 * Живые голоса Rose на sherpa-onnx, полностью на телефоне.
 * Ирина идёт через piper-фонемизатор: русский текст → фонемы → wav.
 *
 * Синтез и воспроизведение блокирующие, вызывать с IO-диспетчера.
 * Любая ошибка возвращается строкой, а не бросается: озвучка не должна
 * ронять разговор, вызывающая сторона переключится на системный голос.
 */
object PiperEngine {

    const val MODEL_FILE = VoiceFiles.PIPER_MODEL

    /**
     * Аварийный выключатель живого голоса. 07.12 включён обратно: причиной
     * вылета был JNI-колбэк, которого не находил Android, а синтез теперь
     * работает без колбэка (generateWithConfig + проигрывание из буфера).
     */
    const val TEMPORARILY_DISABLED = false

    /** Женские голоса Supertonic это sid 0..4; берём третий. */
    private const val SUPERTONIC_SID = 3

    private val engines = HashMap<PiperVoice, OfflineTts>()

    @Volatile private var phonemizerReady = false
    @Volatile private var stopRequested = false
    @Volatile private var currentTrack: AudioTrack? = null

    fun modelDir(context: Context, voice: PiperVoice = PiperVoice.IRINA): File =
        File(context.filesDir, voice.dirName)

    fun isInstalled(context: Context, voice: PiperVoice = PiperVoice.IRINA): Boolean =
        when (voice) {
            PiperVoice.SUPERTONIC -> VoiceFiles.supertonicInstalled(context)
            PiperVoice.IRINA ->
                File(modelDir(context, voice), voice.modelFile).exists() &&
                    File(modelDir(context, voice), "tokens.txt").exists()
        }

    /** null если движок готов, иначе человеческая причина. */
    @Synchronized
    fun ensureLoaded(context: Context, voice: PiperVoice = PiperVoice.IRINA): String? {
        engines[voice]?.let { return null }
        if (!isInstalled(context, voice)) return "голос не скачан"
        return try {
            val dir = modelDir(context, voice).absolutePath
            val engine = when (voice) {
                PiperVoice.SUPERTONIC -> {
                    CrashLog.write("piper", "init model supertonic")
                    OfflineTts(
                        config = OfflineTtsConfig(
                            model = OfflineTtsModelConfig(
                                supertonic = OfflineTtsSupertonicModelConfig(
                                    durationPredictor = "$dir/duration_predictor.int8.onnx",
                                    textEncoder = "$dir/text_encoder.int8.onnx",
                                    vectorEstimator = "$dir/vector_estimator.int8.onnx",
                                    vocoder = "$dir/vocoder.int8.onnx",
                                    ttsJson = "$dir/tts.json",
                                    unicodeIndexer = "$dir/unicode_indexer.bin",
                                    voiceStyle = "$dir/voice.bin",
                                ),
                                numThreads = 2,
                            ),
                            maxNumSentences = 1,
                        ),
                    )
                }

                PiperVoice.IRINA -> {
                    if (!phonemizerReady) {
                        CrashLog.write("piper", "init phonemizer")
                        val code = piperPhonemizeInitialize(context.applicationContext)
                        // espeak при успехе возвращает частоту дискретизации (22050),
                        // ошибка это только отрицательное значение.
                        if (code < 0) return "фонемизатор не поднялся, код $code"
                        phonemizerReady = true
                    }
                    CrashLog.write("piper", "init model irina")
                    OfflineTts(
                        config = getOfflineTtsConfig(
                            modelDir = dir,
                            modelName = voice.modelFile,
                            numThreads = 2,
                        ),
                    )
                }
            }
            engines[voice] = engine
            CrashLog.write("piper", "model ${voice.title} ready, sr=${engine.sampleRate()}")
            null
        } catch (t: Throwable) {
            CrashLog.write("piper", "init ${voice.title} failed: $t")
            engines.remove(voice)
            if (voice == PiperVoice.IRINA) phonemizerReady = false
            "движок не поднялся: ${t.javaClass.simpleName}: ${t.message}"
        }
    }

    /**
     * Говорит текст живым голосом. Возвращает null при успехе,
     * иначе причину, чтобы Voice переключился на системный голос.
     */
    fun speak(
        context: Context,
        text: String,
        rate: Float,
        pitch: Float = 1.0f,
        voice: PiperVoice = PiperVoice.IRINA,
        onDone: () -> Unit,
    ): String? {
        stopRequested = false
        val loadError = ensureLoaded(context, voice)
        if (loadError != null) {
            onDone()
            return loadError
        }
        val engine = engines[voice]
        if (engine == null) {
            onDone()
            return "движок пропал"
        }
        var track: AudioTrack? = null
        var error: String? = null
        try {
            val generated = when (voice) {
                PiperVoice.SUPERTONIC -> {
                    val speakers = engine.numSpeakers()
                    val sid = if (speakers > 0) {
                        SUPERTONIC_SID.coerceIn(0, speakers - 1)
                    } else {
                        0
                    }
                    CrashLog.write("piper", "supertonic speakers=$speakers, sid=$sid")
                    engine.generateWithConfig(
                        text = clean(text),
                        config = GenerationConfig(
                            speed = rate,
                            sid = sid,
                            numSteps = 8,
                            extra = mapOf("lang" to "ru"),
                        ),
                    )
                }

                PiperVoice.IRINA -> {
                    val codepoints = phonemize(context, engine, text)
                    if (codepoints == null || codepoints.isEmpty()) {
                        error = "не из чего синтезировать"
                        null
                    } else {
                        // Синтез одним куском, без колбэка JNI: колбэк ищется
                        // рефлексией по сигнатуре, а лямбда Kotlin может не
                        // совпасть (тот самый вылет).
                        engine.generateWithConfig(
                            text = "",
                            config = GenerationConfig(
                                speed = rate,
                                phonemeCodepoints = codepoints,
                            ),
                        )
                    }
                }
            }
            val samples = generated?.samples ?: FloatArray(0)
            if (samples.isEmpty() && !stopRequested && error == null) {
                error = "синтез вернул тишину"
            }
            CrashLog.write(
                "piper",
                "${voice.title}: samples=${samples.size}, sr=${generated?.sampleRate ?: 0}",
            )
            if (samples.isNotEmpty() && !stopRequested) {
                track = play(generated!!.sampleRate, samples, pitch)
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

    private fun phonemize(
        context: Context,
        engine: OfflineTts,
        text: String,
    ): Array<IntArray>? {
        val voice = engine.lang().ifBlank { "ru" }
        CrashLog.write("piper", "phonemize start, voice=$voice")
        val phonemized = piperPhonemizeText(clean(text), voice) ?: return null
        return try {
            Array(phonemized.numSentences) { index -> phonemized.getPhonemes(index) }
        } finally {
            phonemized.close()
        }
    }

    private fun play(sampleRate: Int, samples: FloatArray, pitch: Float): AudioTrack? {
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
        currentTrack = player
        player.play()
        // Тон: выше 1.0 голос звучит моложе. Темп уже учтён в синтезе.
        if (pitch != 1.0f) {
            try {
                player.playbackParams = player.playbackParams.setPitch(
                    pitch.coerceIn(0.7f, 1.4f),
                )
            } catch (e: Exception) {
                CrashLog.write("piper", "pitch не применился: $e")
            }
        }
        CrashLog.write("piper", "playback start, sr=$sampleRate")

        var offset = 0
        val block = (buffer / 4).coerceAtLeast(1024)
        while (offset < samples.size && !stopRequested) {
            val count = minOf(block, samples.size - offset)
            val written = player.write(samples, offset, count, AudioTrack.WRITE_BLOCKING)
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
        return player
    }

    fun stop() {
        stopRequested = true
        try {
            currentTrack?.pause()
            currentTrack?.flush()
        } catch (_: Exception) {
        }
    }

    private fun clean(text: String): String =
        text
            .replace("**", "")
            .replace(Regex("[`*_#>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
}

