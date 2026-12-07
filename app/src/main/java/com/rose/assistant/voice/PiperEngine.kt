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
import java.io.File

/**
 * Живой голос Rose: Piper Ирина на sherpa-onnx, полностью на телефоне.
 * Синтез и воспроизведение блокирующие, вызывать с IO-диспетчера.
 */
object PiperEngine {

    const val MODEL_FILE = "ru_RU-irina-medium.onnx"

    @Volatile private var tts: OfflineTts? = null
    @Volatile private var phonemizerReady = false
    @Volatile private var stopRequested = false
    @Volatile private var currentTrack: AudioTrack? = null

    fun modelDir(context: Context): File = File(context.filesDir, VoiceFiles.PIPER_DIR)

    fun isInstalled(context: Context): Boolean =
        File(modelDir(context), MODEL_FILE).exists()

    @Synchronized
    fun ensureLoaded(context: Context): Boolean {
        tts?.let { return true }
        if (!isInstalled(context)) return false
        return try {
            if (!phonemizerReady) {
                piperPhonemizeInitialize(context.applicationContext)
                phonemizerReady = true
            }
            val config = getOfflineTtsConfig(
                modelDir = modelDir(context).absolutePath,
                modelName = MODEL_FILE,
                numThreads = 2,
            )
            tts = OfflineTts(config = config)
            true
        } catch (e: Exception) {
            tts = null
            phonemizerReady = false
            false
        }
    }

    fun speak(context: Context, text: String, rate: Float, onDone: () -> Unit) {
        stopRequested = false
        if (!ensureLoaded(context)) {
            onDone()
            return
        }
        val engine = tts
        if (engine == null) {
            onDone()
            return
        }
        var track: AudioTrack? = null
        try {
            val voice = engine.lang().ifBlank { "ru" }
            val phonemized = piperPhonemizeText(clean(text), voice) ?: run {
                onDone()
                return
            }
            val codepoints = Array(phonemized.numSentences) { index ->
                phonemized.getPhonemes(index)
            }
            phonemized.close()

            val sampleRate = engine.sampleRate()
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

            val audio = engine.generateWithConfigAndCallback(
                text = "",
                config = GenerationConfig(speed = rate, phonemeCodepoints = codepoints),
            ) { samples ->
                if (stopRequested) {
                    0
                } else {
                    player.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
                    1
                }
            }

            // Ждём, пока доиграет то, что уже в буфере.
            val totalFrames = audio.samples.size
            val deadline = System.currentTimeMillis() + 20_000
            while (!stopRequested &&
                player.playbackHeadPosition < totalFrames &&
                System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(40)
            }
        } catch (e: Exception) {
            // Тихо: озвучка не должна ронять разговор.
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
