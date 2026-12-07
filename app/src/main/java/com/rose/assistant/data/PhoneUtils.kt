package com.rose.assistant.data

/**
 * Одна нормализация телефона на всё приложение: импорт, ручное добавление,
 * матчинг входящих уведомлений. Раньше эта логика была в трёх копиях.
 */
object PhoneUtils {

    fun digits(raw: String): String = raw.filter { it.isDigit() }

    /** Возвращает номер в виде 7XXXXXXXXXX или null, если это не похоже на телефон. */
    fun normalize(raw: String): String? {
        var digits = digits(raw)
        if (digits.length == 11 && digits.startsWith("8")) digits = "7" + digits.drop(1)
        if (digits.length == 10) digits = "7$digits"
        return digits.takeIf { it.length in 11..15 }
    }
}
