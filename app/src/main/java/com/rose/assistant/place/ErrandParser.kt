package com.rose.assistant.place

/**
 * Поручение: «зайду в аптеку», «надо в банк», «куплю корм».
 *
 * Разбираем только будущие намерения, а не рассказы о прошлом: «я был в
 * банке» поручением не станет. Категория нужна, чтобы напомнить именно в
 * месте нужного типа, а не «где-то рядом».
 */
object ErrandParser {

    data class Errand(val title: String, val category: String)

    /** Слова, по которым видно намерение в будущем. */
    private val intentWords = listOf(
        "зайду", "заеду", "надо", "нужно", "собираюсь", "куплю", "купить",
        "сходить", "загляну", "по пути", "потом в", "вечером в",
    )

    /** Категория по ключевому слову. */
    private val categories = listOf(
        "pharmacy" to listOf("аптек", "лекарств", "таблет"),
        "bank" to listOf("банк", "сбер", "тинькофф", "втб", "альфа-банк"),
        "post" to listOf("почт", "посылк"),
        "study" to listOf("универ", "институт", "пар", "занят", "школ"),
        "shop" to listOf(
            "магазин", "продукт", "корм", "хлеб", "молок", "пятёроч", "пятероч",
            "магнит", "перекрёст", "перекрест", "лент", "ашан",
        ),
        "cafe" to listOf("кафе", "кофе", "обед", "перекус"),
        "sport" to listOf("спортзал", "зал", "тренировк", "фитнес"),
        "health" to listOf("больниц", "поликлиник", "врач"),
        "fuel" to listOf("заправк", "бензин", "азс"),
    )

    fun parse(raw: String): Errand? {
        val text = raw.lowercase().replace('ё', 'е')
        if (text.length < 6) return null
        if (intentWords.none { text.contains(it) }) return null
        val hit = categories.firstOrNull { (_, words) ->
            words.any { text.contains(it) }
        } ?: return null
        return Errand(title = raw.trim().take(120), category = hit.first)
    }

    /** Человеческое название категории для подсказки. */
    fun placeName(category: String): String = when (category) {
        "pharmacy" -> "аптека"
        "bank" -> "банк"
        "post" -> "почта"
        "study" -> "учёба"
        "shop" -> "магазин"
        "cafe" -> "кафе"
        "sport" -> "спортзал"
        "health" -> "больница"
        "fuel" -> "заправка"
        else -> "место"
    }
}
