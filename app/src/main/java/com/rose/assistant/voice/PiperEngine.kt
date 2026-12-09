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
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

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
    /** Номер текущей речи: старый конвейер не должен оживать после стопа. */
    @Volatile private var runId = 0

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
     *
     * 08.12: ответ больше не синтезируется целиком перед стартом. Режем его
     * на предложения: первое заиграло, остальные досинтезируются в фоне и
     * дописываются в тот же AudioTrack. Пауза перед речью падает с «весь
     * ответ» до «первое предложение», а стоп срабатывает между ними.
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
        val token = ++runId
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

        val chunks = chunksFor(context, engine, voice, text)
        if (chunks.isEmpty()) {
            onDone()
            return "не из чего синтезировать"
        }

        var track: AudioTrack? = null
        var error: String? = null
        var played = 0
        val queue = ArrayBlockingQueue<FloatArray>(3)
        val producer = Thread {
            try {
                for (chunk in chunks) {
                    if (token != runId || stopRequested) break
                    val samples = synthesize(engine, voice, chunk, rate)
                    if (samples == null) {
                        error = error ?: "ошибка голоса"
                        continue
                    }
                    if (samples.isEmpty()) continue
                    // Очередь на пару кусков: синтез следующего идёт, пока играет текущий.
                    while (queue.remainingCapacity() == 0) {
                        if (token != runId || stopRequested) break
                        Thread.sleep(15)
                    }
                    if (token != runId || stopRequested) break
                    queue.offer(samples)
                }
            } catch (_: InterruptedException) {
                // Стоп прерывает поток синтеза: это штатно, не ошибка.
            } catch (t: Throwable) {
                CrashLog.write("piper", "speak failed: $t")
                if (error == null) {
                    error = "ошибка голоса: ${t.javaClass.simpleName}: ${t.message}"
                }
            } finally {
                // Сигнал конца обязан дойти до потребителя, даже если очередь
                // полна: иначе речь висела бы до таймаута стопа. Но стоп
                // прерывает поток, и тогда END уже никому не нужен.
                while (true) {
                    if (token != runId || stopRequested) break
                    val added = try {
                        queue.offer(END, 100, TimeUnit.MILLISECONDS)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                    if (added) break
                }
            }
        }.apply {
            isDaemon = true
            name = "rose-tts"
        }
        producer.start()

        try {
            var first: FloatArray? = null
            while (first == null) {
                if (token != runId || stopRequested) break
                first = queue.poll(100, TimeUnit.MILLISECONDS)
            }
            val head = first
            if (head != null && head.isNotEmpty() && token == runId && !stopRequested) {
                track = createTrack(engine.sampleRate(), pitch)
            }
            val player = track
            if (head != null && head.isNotEmpty() && player != null) {
                var chunk: FloatArray? = head
                var totalWritten = 0L
                while (chunk != null) {
                    if (token != runId || stopRequested) break
                    if (chunk.isEmpty()) break
                    // Пишем сразу, не дожидаясь, пока предыдущий кусок доиграет:
                    // очередь держит синтез впереди, а write сам тормозит, когда
                    // буфер полон.
                    played += write(player, chunk)
                    totalWritten = played.toLong()
                    // Следующий кусок ждём столько, сколько нужно. Раньше здесь
                    // стоял poll(400 мс), и если синтез предложения занимал
                    // больше, речь обрывалась на полуслове.
                    var next: FloatArray? = null
                    while (next == null) {
                        if (token != runId || stopRequested) break
                        next = queue.poll(100, TimeUnit.MILLISECONDS)
                    }
                    chunk = next
                }
                // Дождаться, пока доиграет то, что уже в буфере.
                val deadline = System.currentTimeMillis() + 60_000
                while (token == runId && !stopRequested &&
                    player.playbackHeadPosition < totalWritten &&
                    System.currentTimeMillis() < deadline
                ) {
                    Thread.sleep(20)
                }
            }
        } catch (t: Throwable) {
            CrashLog.write("piper", "speak failed: $t")
            error = error ?: "ошибка голоса: ${t.javaClass.simpleName}: ${t.message}"
        } finally {
            currentTrack = null
            producer.interrupt()
            try {
                track?.stop()
            } catch (_: Exception) {
            }
            try {
                track?.release()
            } catch (_: Exception) {
            }
            CrashLog.write("piper", "${voice.title}: frames=$played, chunks=${chunks.size}")
            // Ничего не сыграли — пусть Voice переключится на системный голос.
            if (played == 0 && error == null) error = "синтез вернул тишину"
            onDone()
        }
        return if (played > 0) null else error
    }

    /** Куски для конвейера: у Ирины это готовые фонемы по предложениям. */
    private fun chunksFor(
        context: Context,
        engine: OfflineTts,
        voice: PiperVoice,
        text: String,
    ): List<Chunk> = when (voice) {
        PiperVoice.IRINA -> {
            val codepoints = phonemize(context, engine, text)
            codepoints?.map { Chunk.Phonemes(it) }.orEmpty()
        }

        PiperVoice.SUPERTONIC -> splitSentences(clean(text)).map { Chunk.Plain(it) }
    }

    private fun synthesize(
        engine: OfflineTts,
        voice: PiperVoice,
        chunk: Chunk,
        rate: Float,
    ): FloatArray? = try {
        val generated = when (chunk) {
            is Chunk.Phonemes -> engine.generateWithConfig(
                text = "",
                config = GenerationConfig(
                    speed = rate,
                    phonemeCodepoints = arrayOf(chunk.codepoints),
                ),
            )

            is Chunk.Plain -> engine.generateWithConfig(
                text = chunk.text,
                config = GenerationConfig(
                    speed = rate,
                    sid = if (engine.numSpeakers() > 0) {
                        SUPERTONIC_SID.coerceIn(0, engine.numSpeakers() - 1)
                    } else {
                        0
                    },
                    numSteps = 8,
                    extra = mapOf("lang" to "ru"),
                ),
            )
        }
        generated?.samples ?: FloatArray(0)
    } catch (t: Throwable) {
        CrashLog.write("piper", "${voice.title} chunk failed: $t")
        null
    }

    /** Делит ответ на предложения: каждое синтезируется и играет отдельно. */
    private fun splitSentences(text: String): List<String> {
        val parts = text.split(Regex("(?<=[.!?…])\\s+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (parts.size <= 1) return listOf(text)
        // Совсем короткие хвосты приклеиваем к предыдущему предложению,
        // чтобы не гонять нейросеть ради «Да.».
        val merged = ArrayList<String>()
        for (part in parts) {
            if (part.length < 8 && merged.isNotEmpty()) {
                merged[merged.lastIndex] = merged.last() + " " + part
            } else {
                merged += part
            }
        }
        return merged
    }

    private fun createTrack(sampleRate: Int, pitch: Float): AudioTrack? = try {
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
        player
    } catch (t: Throwable) {
        CrashLog.write("piper", "track failed: $t")
        null
    }

    /** Пишет кусок в трек блоками и честно уважает стоп. */
    private fun write(player: AudioTrack, samples: FloatArray): Int {
        var offset = 0
        val block = 4096
        while (offset < samples.size && !stopRequested) {
            val count = minOf(block, samples.size - offset)
            val written = player.write(samples, offset, count, AudioTrack.WRITE_BLOCKING)
            if (written <= 0) break
            offset += written
        }
        return offset
    }

    /** Заранее поднять модель в фоне: первый ответ не ждёт загрузку с диска. */
    fun preload(context: Context, voice: PiperVoice = PiperVoice.IRINA) {
        if (engines[voice] != null) return
        Thread {
            runCatching { ensureLoaded(context.applicationContext, voice) }
        }.apply {
            isDaemon = true
            name = "rose-tts-preload"
        }.start()
    }

    private sealed class Chunk {
        class Phonemes(val codepoints: IntArray) : Chunk()
        class Plain(val text: String) : Chunk()
    }

    private val END = FloatArray(0)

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

