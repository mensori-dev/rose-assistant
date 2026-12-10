package com.rose.assistant.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.rose.assistant.CrashLog
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.Reader
import kotlin.math.max
import kotlin.math.min

/**
 * Файлы вложений на диске и безопасная работа с картинками.
 *
 * Полные 12 МП снимки в память не поднимаем: сначала меряем размеры,
 * потом декодируем с inSampleSize. Даже десять фото подряд проходят
 * через один-два битмапа за шаг, а не через десять сразу.
 */
object AttachmentStore {

    const val IMAGE_DIR = "chat_images"
    const val TEXT_DIR = "chat_files"

    /** Максимальная сторона картинки на диске и в запросе. */
    const val IMAGE_SIDE = 1024
    private const val BATCH_SIDE = 768
    private const val JPEG_QUALITY = 82
    private const val BATCH_QUALITY = 74

    /** Сколько символов берём из одного текстового файла. */
    const val TEXT_CHAR_LIMIT = 32_000

    /** Общий бюджет байт на картинки одного запроса: дальше жмём повторно. */
    private const val BATCH_BUDGET_BYTES = 4_500_000

    fun absolutePath(context: Context, item: ChatAttachment): String {
        val dir = if (item.kind == AttachmentKind.IMAGE) IMAGE_DIR else TEXT_DIR
        return File(File(context.filesDir, dir), item.file).absolutePath
    }

    fun displayName(context: Context, uri: Uri): String? =
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
        }.getOrNull()

    /** Сжимает выбранное фото и кладёт в filesDir/chat_images. */
    fun saveImage(context: Context, uri: Uri): PendingAttachment? = try {
        val name = displayName(context, uri) ?: "фото.jpg"
        val bitmap = decodeSampled(context, uri, IMAGE_SIDE) ?: return null
        val scaled = scaleDown(bitmap, IMAGE_SIDE)
        val dir = File(context.filesDir, IMAGE_DIR).apply { mkdirs() }
        val file = "img_${System.nanoTime()}.jpg"
        try {
            File(dir, file).outputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
        } finally {
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
        }
        PendingAttachment(
            kind = AttachmentKind.IMAGE,
            name = name,
            path = File(dir, file).absolutePath,
            size = File(dir, file).length(),
        )
    } catch (t: Throwable) {
        CrashLog.write("image", "attach failed: $t")
        null
    }

    /**
     * Копирует текстовый файл в filesDir/chat_files, обрезая до [TEXT_CHAR_LIMIT].
     * Бинарники и PDF сюда не попадают: их отсекает вызывающий по имени.
     */
    fun saveText(context: Context, uri: Uri): PendingAttachment? = try {
        val name = displayName(context, uri) ?: "файл.txt"
        val text = context.contentResolver.openInputStream(uri)?.use { input ->
            input.bufferedReader(Charsets.UTF_8).use { reader -> readLimited(reader, TEXT_CHAR_LIMIT) }
        } ?: return null
        // Нулевой байт — верный признак бинарника, который назвали .txt.
        if (text.indexOf('\u0000') >= 0) return null
        val dir = File(context.filesDir, TEXT_DIR).apply { mkdirs() }
        val file = "file_${System.nanoTime()}.txt"
        File(dir, file).writeText(text, Charsets.UTF_8)
        PendingAttachment(
            kind = AttachmentKind.TEXT,
            name = name,
            path = File(dir, file).absolutePath,
            size = text.toByteArray(Charsets.UTF_8).size.toLong(),
        )
    } catch (t: Throwable) {
        CrashLog.write("image", "text attach failed: $t")
        null
    }

    fun readText(path: String?): String? {
        if (path.isNullOrBlank()) return null
        return runCatching {
            val file = File(path)
            if (file.exists()) file.readText(Charsets.UTF_8) else null
        }.getOrNull()
    }

    /**
     * Батч картинок в base64. Если десять фото вместе весят слишком много,
     * все пережимаются до 768 px: лучше чуть мягче, чем OOM или отказ сервера.
     */
    fun imagePayloads(paths: List<String>): List<String> {
        val raw = paths.mapNotNull { path ->
            runCatching {
                val file = File(path)
                if (file.exists()) file.readBytes() else null
            }.getOrNull()
        }
        if (raw.isEmpty()) return emptyList()
        if (raw.sumOf { it.size } <= BATCH_BUDGET_BYTES) {
            return raw.map { Base64.encodeToString(it, Base64.NO_WRAP) }
        }
        CrashLog.write("image", "batch ${raw.size} шт > бюджета, жму до ${BATCH_SIDE}px")
        return paths.mapNotNull { path -> compressedBase64(path, BATCH_SIDE, BATCH_QUALITY) }
    }

    /** Битмап, уменьшенный при декодировании: для превью и ленты хватает. */
    fun decodeSampled(path: String?, targetPx: Int): Bitmap? {
        if (path.isNullOrBlank()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, targetPx)
            }
            BitmapFactory.decodeFile(path, options)
        }.getOrNull()
    }

    private fun decodeSampled(context: Context, uri: Uri, targetPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, targetPx)
        }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        }
    }

    private fun compressedBase64(path: String, side: Int, quality: Int): String? {
        val bitmap = decodeSampled(path, side) ?: return null
        val scaled = scaleDown(bitmap, side)
        return try {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } finally {
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
        }
    }

    private fun scaleDown(bitmap: Bitmap, side: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= side) return bitmap
        val scale = side.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true,
        )
    }

    /** Степень двойки: стандартный приём BitmapFactory, память режется сразу. */
    internal fun sampleSize(width: Int, height: Int, targetPx: Int): Int {
        if (width <= 0 || height <= 0 || targetPx <= 0) return 1
        var sample = 1
        val longest = max(width, height)
        while (longest / (sample * 2) >= targetPx) sample *= 2
        return sample
    }

    private fun readLimited(reader: Reader, limit: Int): String {
        val out = StringBuilder()
        val buffer = CharArray(8 * 1024)
        while (out.length < limit) {
            val read = reader.read(buffer)
            if (read <= 0) break
            out.append(buffer, 0, min(read, limit - out.length))
        }
        return out.toString()
    }
}
