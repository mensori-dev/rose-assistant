package com.rose.assistant.data

import android.content.Context
import org.json.JSONArray

/**
 * Живые подтверждения действий без повторов.
 *
 * Модель формулирует фразу сама, но если не успела, в дело идёт запасной
 * вариант. Здесь храним последние сказанные фразы: новый ответ не должен
 * повторять их, иначе Rose снова звучит как автоответчик.
 *
 * Ещё здесь женский род: если модель случайно скажет «понял», текст
 * поправляется на «поняла». Это страховка, а не замена характеру.
 */
object ActionStyle {

    private const val PREFS = "rose_action_style"
    private const val KEY_RECENT = "recent"
    private const val KEEP = 14

    /** Последние формулировки: их не повторяем и подсказываем модели. */
    @Synchronized
    fun recent(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RECENT, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
    }

    @Synchronized
    fun remember(context: Context, phrase: String) {
        val clean = phrase.trim()
        if (clean.isBlank()) return
        val items = (listOf(clean) + recent(context).filterNot { it == clean }).take(KEEP)
        val array = JSONArray()
        items.forEach { array.put(it) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT, array.toString())
            .apply()
    }

    /**
     * Выбрать запасную фразу, которой давно не было. Если все варианты уже
     * звучали, берём самый старый: лучше повтор через две недели, чем каждый раз
     * одно и то же.
     */
    @Synchronized
    fun pick(context: Context, variants: List<String>): String {
        val clean = variants.map { it.trim() }.filter { it.isNotBlank() }
        if (clean.isEmpty()) return "Сделала."
        val used = recent(context)
        val fresh = clean.filterNot { used.contains(it) }
        val next = if (fresh.isNotEmpty()) {
            fresh[(Math.random() * fresh.size).toInt().coerceIn(0, fresh.lastIndex)]
        } else {
            clean.first()
        }
        remember(context, next)
        return next
    }

    /**
     * Женский род для Rose. Меняем целые слова, но не трогаем чужие цитаты:
     * если рядом «он», «она», «ты» — это не про Rose, оставляем как есть.
     * Слова через дефис тоже не трогаем.
     */
    fun feminize(text: String): String {
        if (text.isBlank()) return text
        var result = text
        for ((male, female) in PAIRS) {
            val regex = Regex(
                "(?<![а-яёa-z-])$male(?![а-яёa-z-])",
                RegexOption.IGNORE_CASE,
            )
            result = regex.replace(result) { match ->
                val before = result.substring(maxOf(0, match.range.first - 32), match.range.first)
                if (THIRD_PERSON.containsMatchIn(before)) {
                    match.value
                } else {
                    val word = match.value
                    if (word.first().isUpperCase()) {
                        female.replaceFirstChar { it.uppercase() }
                    } else {
                        female
                    }
                }
            }
        }
        return result
    }

    /** «он сказал», «ты понял»: это не Rose, род не меняем. */
    private val THIRD_PERSON = Regex(
        "(?<![а-яёa-z])(он|она|они|ты|вы|его|её|ее|их|ему|ей)\\s+(?:\\S+\\s+){0,2}$",
        RegexOption.IGNORE_CASE,
    )

    private val PAIRS = listOf(
        "понял" to "поняла",
        "сделал" to "сделала",
        "записал" to "записала",
        "поставил" to "поставила",
        "нашёл" to "нашла",
        "нашел" to "нашла",
        "сказал" to "сказала",
        "увидел" to "увидела",
        "забыл" to "забыла",
        "хотел" to "хотела",
        "смог" to "смогла",
        "пришёл" to "пришла",
        "пришел" to "пришла",
        "ушёл" to "ушла",
        "ушел" to "ушла",
        "включил" to "включила",
        "выключил" to "выключила",
        "открыл" to "открыла",
        "закрыл" to "закрыла",
        "проверил" to "проверила",
        "подумал" to "подумала",
        "решил" to "решила",
        "заметил" to "заметила",
        "услышал" to "услышала",
        "ответил" to "ответила",
        "успел" to "успела",
        "начал" to "начала",
        "закончил" to "закончила",
        "выбрал" to "выбрала",
        "должен" to "должна",
        "готов" to "готова",
        "уверен" to "уверена",
        "рад" to "рада",
    )
}
