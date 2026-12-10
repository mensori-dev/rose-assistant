package com.rose.assistant.data

/** Сколько вложений помещается в одно сообщение. */
const val MAX_ATTACHMENTS = 10

/** Что за вложение: картинка уходит в модель как image_url, текст — в промпт. */
enum class AttachmentKind(val key: String) {
    IMAGE("img"),
    TEXT("txt"),
    ;

    companion object {
        fun fromKey(key: String): AttachmentKind? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Вложение, которое уже лежит в filesDir и записано в базу.
 * [file] — имя файла внутри папки своего типа, а не абсолютный путь:
 * так переезд данных приложения не ломает старые сообщения.
 */
data class ChatAttachment(
    val kind: AttachmentKind,
    val name: String,
    val file: String,
)

/** Вложение, выбранное в поле ввода, но ещё не отправленное. */
data class PendingAttachment(
    val kind: AttachmentKind,
    val name: String,
    val path: String,
    val size: Long = 0L,
)

/**
 * Строка вложений в базе: «тип\u0001имя\u0001файл» через перевод строки.
 * Формат простой и переживает любые имена: разделители вычищаются при записи.
 */
object AttachmentCodec {

    private const val FIELD = '\u0001'
    private const val ROW = "\n"

    fun encode(items: List<ChatAttachment>): String =
        items.filter { it.file.isNotBlank() }
            .joinToString(ROW) { item ->
                listOf(item.kind.key, sanitize(item.name), sanitize(item.file))
                    .joinToString(FIELD.toString())
            }

    fun decode(raw: String?): List<ChatAttachment> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(ROW)
            .asSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split(FIELD)
                if (parts.size < 3) return@mapNotNull null
                val kind = AttachmentKind.fromKey(parts[0].trim()) ?: return@mapNotNull null
                val file = parts[2].trim()
                if (file.isBlank()) return@mapNotNull null
                ChatAttachment(
                    kind = kind,
                    name = parts[1].trim().ifBlank { file },
                    file = file,
                )
            }
            .take(MAX_ATTACHMENTS)
            .toList()
    }

    /** Имя и файл не должны ломать строку: разделители превращаем в пробел. */
    private fun sanitize(value: String): String =
        value.replace(ROW, " ").replace(FIELD, ' ').trim()
}

/** Сколько из [picked] новых вложений ещё влезет: остаток лимита. */
fun fitToLimit(current: Int, picked: Int, max: Int = MAX_ATTACHMENTS): Int =
    (max - current.coerceAtLeast(0)).coerceAtLeast(0).coerceAtMost(picked.coerceAtLeast(0))

/** Расширения, которые читаем на устройстве и отдаём модели текстом. */
val TEXT_EXTENSIONS: Set<String> = setOf(
    "txt", "md", "markdown", "kt", "kts", "java", "xml", "json", "csv", "tsv",
    "py", "js", "ts", "html", "css", "yaml", "yml", "toml", "ini", "cfg", "conf",
    "log", "sql", "sh", "bat", "ps1", "gradle", "properties", "srt", "vtt", "env",
)

/** Файлы без расширения, которые точно текст: README, LICENSE и подобные. */
private val TEXT_NAMES: Set<String> = setOf(
    "readme", "license", "dockerfile", "makefile", ".gitignore", ".editorconfig",
)

fun fileExtension(name: String): String =
    name.substringAfterLast('.', "").lowercase()

fun isTextFileName(name: String): Boolean {
    if (fileExtension(name) in TEXT_EXTENSIONS) return true
    return name.lowercase() in TEXT_NAMES
}
