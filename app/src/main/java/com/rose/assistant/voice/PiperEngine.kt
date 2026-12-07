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
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.k2fsa.sherpa.onnx.getOfflineTtsConfig
import com.rose.assistant.CrashLog
import java.io.File

/** Офлайн-голоса, которые Rose умеет держать на телефоне. */
enum class PiperVoice(val dirName: String, val modelFile: String, val title: String) {
    IRINA(VoiceFiles.PIPER_DIR, VoiceFiles.PIPER_MODEL, "Ирина"),
    MMS(VoiceFiles.MMS_DIR, VoiceFiles.MMS_MODEL, "MMS"),
    ;

    companion object {
        fun of(mode: String): PiperVoice = if (mode == VoiceFiles.VOICE_MMS) MMS else IRINA
    }
}

/**
 * Живые голоса Rose на sherpa-onnx, полностью на телефоне.
 * Ирина идёт через piper-фонемизатор, MMS работает по буквам: у неё
 * в tokens.txt кириллица, поэтому espeak ей не нужен.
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

    private val engines = HashMap<PiperVoice, OfflineTts>()

    @Volatile private var phonemizerReady = false
    @Volatile private var stopRequested = false
    @Volatile private var currentTrack: AudioTrack? = null

    fun modelDir(context: Context, voice: PiperVoice = PiperVoice.IRINA): File =
        File(context.filesDir, voice.dirName)

    fun isInstalled(context: Context, voice: PiperVoice = PiperVoice.IRINA): Boolean =
        File(modelDir(context, voice), voice.modelFile).exists() &&
            File(modelDir(context, voice), "tokens.txt").exists()

    /** null если движок готов, иначе человеческая причина. */
    @Synchronized
    fun ensureLoaded(context: Context, voice: PiperVoice = PiperVoice.IRINA): String? {
        engines[voice]?.let { return null }
        if (!isInstalled(context, voice)) return "голос не скачан"
        return try {
            val dir = modelDir(context, voice).absolutePath
            val engine = when (voice) {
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

                PiperVoice.MMS -> {
                    CrashLog.write("piper", "init model mms")
                    OfflineTts(
                        config = OfflineTtsConfig(
                            model = OfflineTtsModelConfig(
                                vits = OfflineTtsVitsModelConfig(
                                    model = File(dir, voice.modelFile).absolutePath,
                                    tokens = File(dir, "tokens.txt").absolutePath,
                                ),
                                numThreads = 2,
                            ),
                            maxNumSentences = 1,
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

                // MMS читает по буквам своим character-frontend: цифры
                // разворачиваем в слова, остальное она разберёт сама.
                PiperVoice.MMS -> engine.generate(
                    text = Numbers.toWords(clean(text)),
                    sid = 0,
                    speed = rate,
                )
            }
            val samples = generated?.samples ?: FloatArray(0)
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

/** Русские числительные для голоса: MMS не умеет читать цифры как числа. */
object Numbers {

    private val units = listOf(
        "ноль", "один", "два", "три", "четыре", "пять", "шесть", "семь", "восемь", "девять",
        "десять", "одиннадцать", "двенадцать", "тринадцать", "четырнадцать",
        "пятнадцать", "шестнадцать", "семнадцать", "восемнадцать", "девятнадцать",
    )
    private val tens = listOf(
        "", "", "двадцать", "тридцать", "сорок", "пятьдесят",
        "шестьдесят", "семьдесят", "восемьдесят", "девяносто",
    )
    private val hundreds = listOf(
        "", "сто", "двести", "триста", "четыреста", "пятьсот",
        "шестьсот", "семьсот", "восемьсот", "девятьсот",
    )

    fun toWords(text: String): String =
        Regex("\\d+").replace(text) { match ->
            runCatching { say(match.value.toLong()) }.getOrDefault(match.value)
        }

    private fun say(value: Long): String {
        if (value == 0L) return "ноль"
        if (value < 0) return "минус " + say(-value)
        val parts = ArrayList<String>()
        var rest = value
        val millions = rest / 1_000_000
        if (millions > 0) {
            parts += triplet(millions, feminine = false)
            parts += plural(millions, "миллион", "миллиона", "миллионов")
            rest %= 1_000_000
        }
        val thousands = rest / 1_000
        if (thousands > 0) {
            parts += triplet(thousands, feminine = true)
            parts += plural(thousands, "тысяча", "тысячи", "тысяч")
            rest %= 1_000
        }
        if (rest > 0) parts += triplet(rest, feminine = false)
        return parts.filter { it.isNotBlank() }.joinToString(" ")
    }

    private fun triplet(value: Long, feminine: Boolean): String {
        val parts = ArrayList<String>()
        val h = (value / 100).toInt()
        val t = ((value % 100) / 10).toInt()
        val u = (value % 10).toInt()
        if (h > 0) parts += hundreds[h]
        when {
            t == 1 -> parts += units[10 + u]
            else -> {
                if (t > 1) parts += tens[t]
                if (u > 0) {
                    parts += when {
                        !feminine -> units[u]
                        u == 1 -> "одна"
                        u == 2 -> "две"
                        else -> units[u]
                    }
                }
            }
        }
        return parts.joinToString(" ")
    }

    private fun plural(value: Long, one: String, few: String, many: String): String {
        val mod100 = (value % 100).toInt()
        val mod10 = (value % 10).toInt()
        return when {
            mod100 in 11..14 -> many
            mod10 == 1 -> one
            mod10 in 2..4 -> few
            else -> many
        }
    }
}
