package com.rose.assistant.wake

/**
 * Что считать обращением к Rose.
 *
 * Английский детектор на русскую речь не срабатывает, поэтому имя проверяем
 * по тексту русской модели распознавания. Здесь только чистая логика: её
 * удобно проверять тестами без телефона.
 */
object WakeWords {

    /** Точные формы, которые встречаются в живой речи. */
    private val exact = setOf(
        "роза",
        "роуз",
        "роз",
        "розу",
        "розы",
        "розе",
        "розой",
        "роузи",
        "рози",
        "розочка",
    )

    /** Основы для мягкого совпадения: одна ошибка распознавания не беда. */
    private val bases = listOf("роза", "роуз")

    fun matches(raw: String): Boolean {
        val words = words(raw)
        if (words.isEmpty()) return false
        if (words.any { it in exact }) return true
        // Модель может услышать «роса» или «розу» с одной ошибкой. Слишком
        // короткие слова не трогаем: «рос» и «раз» иначе открывали чат.
        // Первая буква должна быть «р», иначе «коза» и «поза» тоже подойдут.
        return words.any { word ->
            word.length in 4..6 &&
                (word.startsWith("р") || word.startsWith("r")) &&
                bases.any { distance(word, it) <= 1 }
        }
    }

    /**
     * В реплике только имя, без просьбы. Такой хвост после пробуждения
     * («Роза» ещё раз) не должен уходить в чат как сообщение.
     */
    fun isOnlyName(raw: String): Boolean {
        val words = words(raw)
        return words.size == 1 && matches(raw)
    }

    private fun words(raw: String): List<String> = raw.lowercase()
        .replace('ё', 'е')
        .split(Regex("[^а-я]+"))
        .filter { it.isNotBlank() }

    /** Расстояние Левенштейна: им меряем «почти совпало». */
    internal fun distance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(
                    previous[j] + 1,
                    current[j - 1] + 1,
                    previous[j - 1] + cost,
                )
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }
}
