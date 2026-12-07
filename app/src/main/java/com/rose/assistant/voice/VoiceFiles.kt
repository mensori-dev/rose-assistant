package com.rose.assistant.voice

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Модели, которые Rose скачивает один раз: живой голос и детектор слова «Роуз».
 */
object VoiceFiles {

    const val PIPER_DIR = "voice-piper"
    const val SUPERTONIC_DIR = "voice-supertonic"
    const val KWS_DIR = "voice-kws"
    const val ASR_DIR = "voice-asr"
    const val PIPER_MODEL = "ru_RU-irina-medium.onnx"
    const val VOICE_SUPERTONIC = "supertonic"
    const val KWS_ENCODER = "encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx"
    const val KWS_DECODER = "decoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx"
    const val KWS_JOINER = "joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx"
    const val ASR_ENCODER = "encoder.int8.onnx"
    const val ASR_DECODER = "decoder.onnx"
    const val ASR_JOINER = "joiner.int8.onnx"

    private const val BASE =
        "https://github.com/mensori-dev/rose-assistant/releases/download/voice-pack-v1"

    private val SUPERTONIC_FILES = listOf(
        "duration_predictor.int8.onnx",
        "text_encoder.int8.onnx",
        "vector_estimator.int8.onnx",
        "vocoder.int8.onnx",
        "tts.json",
        "unicode_indexer.bin",
        "voice.bin",
    )

    const val PIPER_URL = "$BASE/rose-voice-irina.zip"
    const val SUPERTONIC_URL = "$BASE/rose-voice-supertonic-ru.zip"
    const val KWS_URL = "$BASE/rose-kws.zip"
    const val ASR_URL = "$BASE/rose-asr-ru.zip"

    fun piperDir(context: Context): File = File(context.filesDir, PIPER_DIR)

    fun supertonicDir(context: Context): File = File(context.filesDir, SUPERTONIC_DIR)

    fun kwsDir(context: Context): File = File(context.filesDir, KWS_DIR)

    fun asrDir(context: Context): File = File(context.filesDir, ASR_DIR)

    fun piperInstalled(context: Context): Boolean =
        File(piperDir(context), PIPER_MODEL).exists() &&
            File(piperDir(context), "tokens.txt").exists()

    fun supertonicInstalled(context: Context): Boolean =
        SUPERTONIC_FILES.all { File(supertonicDir(context), it).exists() }

    /** Скачан ли голос для сохранённого режима (system не качается). */
    fun installedFor(context: Context, voiceMode: String): Boolean = when (voiceMode) {
        VOICE_SUPERTONIC -> supertonicInstalled(context)
        "piper" -> piperInstalled(context)
        else -> true
    }

    fun kwsInstalled(context: Context): Boolean =
        listOf(KWS_ENCODER, KWS_DECODER, KWS_JOINER, "tokens.txt").all {
            File(kwsDir(context), it).exists()
        }

    fun asrInstalled(context: Context): Boolean =
        listOf(ASR_ENCODER, ASR_DECODER, ASR_JOINER, "tokens.txt").all {
            File(asrDir(context), it).exists()
        }

    /**
     * Скачивает zip и распаковывает его в targetDir. Блокирующая, вызывать с IO.
     * onProgress получает 0..1.
     */
    fun download(
        context: Context,
        urlString: String,
        targetDir: File,
        onProgress: (Float) -> Unit,
    ): Boolean {
        val temp = File(context.cacheDir, "rose-download.zip")
        return try {
            val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 300_000
                instanceFollowRedirects = true
                requestMethod = "GET"
            }
            connection.connect()
            if (connection.responseCode !in 200..299) {
                connection.disconnect()
                return false
            }
            val total = connection.contentLengthLong
            var read = 0L
            connection.inputStream.use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        read += count
                        if (total > 0) onProgress((read.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            connection.disconnect()
            onProgress(1f)
            // Распаковываем рядом, а старый голос трогаем только после успеха.
            val staging = File(targetDir.parentFile, targetDir.name + ".new")
            if (!unzip(temp, staging)) {
                staging.deleteRecursively()
                return false
            }
            if (targetDir.exists() && !targetDir.deleteRecursively()) {
                staging.deleteRecursively()
                return false
            }
            if (!staging.renameTo(targetDir)) {
                runCatching { staging.copyRecursively(targetDir, overwrite = true) }
                staging.deleteRecursively()
                if (!targetDir.exists()) return false
            }
            true
        } catch (e: Exception) {
            false
        } finally {
            temp.delete()
        }
    }

    private fun unzip(zip: File, targetDir: File): Boolean {
        return try {
            if (targetDir.exists()) targetDir.deleteRecursively()
            targetDir.mkdirs()
            ZipInputStream(zip.inputStream()).use { stream ->
                while (true) {
                    val entry = stream.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val name = entry.name.substringAfterLast('/')
                    if (name.isBlank() || name.contains("..")) continue
                    val out = File(targetDir, name)
                    FileOutputStream(out).use { output ->
                        stream.copyTo(output)
                    }
                }
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
