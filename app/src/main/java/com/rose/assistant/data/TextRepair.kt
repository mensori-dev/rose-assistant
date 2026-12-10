package com.rose.assistant.data

/**
 * Починка текста, который когда-то прочитали не в той кодировке.
 *
 * Признак: вместо русского в настройках лежат «╨в╤Л» и «тАФ». Это UTF-8
 * байты, показанные как IBM866. Обратный путь возвращает исходный русский
 * текст: байты IBM866 → UTF-8.
 */
object TextRepair {

    fun looksBroken(text: String): Boolean =
        text.contains('\u2568') || text.contains('\u2564') || text.contains("тАФ")

    fun fix(text: String): String? = runCatching {
        val bytes = text.toByteArray(charset("IBM866"))
        val decoded = bytes.toString(Charsets.UTF_8)
        decoded.takeIf {
            it.isNotBlank() && !it.contains('\uFFFD') && !looksBroken(it)
        }
    }.getOrNull()
}
