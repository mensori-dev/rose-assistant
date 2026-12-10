package com.rose.assistant.ui.island

/**
 * Живые формулировки островка. Держим их отдельно от Compose и службы:
 * так их можно проверить тестами и не искать строки по всему файлу.
 *
 * Правило простое: фраза должна звучать как человек, который думает, а не
 * как спиннер загрузки. Поэтому «Думаю…» не висит вечно, а мягко уступает
 * «Смотрю глубже…» и «Секунду…».
 */
object IslandCopy {

    /** Порог, после которого «Думаю…» уже нечестно: запрос явно дольше обычного. */
    const val THINK_DEEP_MS = 2_500L

    /** Совсем долгий запрос: человеку уже нужна не поза, а честное «Секунду…». */
    const val THINK_LONG_MS = 7_000L

    /** Сколько живёт подсказка после ответа, пока остров не свернулся. */
    fun lingerHint(): String = "Слушаю, если что…"

    /** Статус генерации по фактическому времени ожидания. */
    fun thinking(elapsedMs: Long): String = when {
        elapsedMs < THINK_DEEP_MS -> "Думаю…"
        elapsedMs < THINK_LONG_MS -> "Смотрю глубже…"
        else -> "Секунду…"
    }

    /** Одна строка без переводов и двойных пробелов: для пилюли и шторки. */
    fun oneLine(text: String): String = text
        .replace('\n', ' ')
        .replace('\r', ' ')
        .replace('\t', ' ')
        .split(' ')
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .trim()

    /**
     * Умное сокращение по границе слова. Если место есть, текст не трогаем.
     * Если обрезка попала внутрь слова, отступаем к последнему пробелу, но
     * только когда он не в самом начале: иначе длинное слово останется совсем
     * без смысла. Многоточие одно, хвостовая пунктуация срезается.
     */
    fun shorten(text: String, max: Int): String {
        val clean = oneLine(text)
        if (clean.isEmpty()) return ""
        if (max <= 1) return "…"
        if (clean.length <= max) return clean
        var end = max - 1
        if (end < 1) return "…"
        val cutInsideWord = clean[end] != ' ' && clean[end - 1] != ' '
        if (cutInsideWord) {
            val space = clean.lastIndexOf(' ', end)
            if (space > max / 2) end = space
        }
        val cut = clean.substring(0, end)
            .trimEnd()
            .trimEnd(',', '.', ':', ';', '!', '?', '…', '—', '-')
        return if (cut.isEmpty()) "…" else "$cut…"
    }

    /** Строка для заголовка импульса: «Через 20 мин: …». */
    fun nudgeTitle(text: String, minutes: Int): String = when {
        minutes <= 1 -> "Скоро: ${oneLine(text)}"
        else -> "Через $minutes мин: ${oneLine(text)}"
    }

    /** Тихое «кстати» про незакрытый сюжет: один раз, без нажима. */
    fun threadTitle(topic: String): String = "Кстати, как там: ${oneLine(topic)}?"
}
