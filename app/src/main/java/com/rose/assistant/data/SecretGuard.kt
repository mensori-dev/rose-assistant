package com.rose.assistant.data

/**
 * Что нельзя хранить и синхронизировать: пароли, коды из смс, токены, номера
 * карт и CVV. Всё остальное личное человек помнит, и это нормально.
 *
 * Фильтр стоит на входе в память, а не на выходе: если секрет один раз попал
 * в базу, вычищать его из GitHub-истории потом бессмысленно.
 */
object SecretGuard {

    private val patterns = listOf(
        Regex("(?i)парол\\w*"),
        Regex("(?i)\\bпин\\s*код\\b"),
        Regex("(?i)код\\w*\\s+(из\\s+)?(смс|sms)"),
        Regex("(?i)токен|\\btoken\\b"),
        Regex("(?i)\\bcvv\\b|cvc"),
        Regex("\\b\\d{16}\\b"),
        Regex("\\b\\d{4}\\s?\\d{4}\\s?\\d{4}\\s?\\d{4}\\b"),
    )

    fun hasSecret(text: String): Boolean = patterns.any { it.containsMatchIn(text) }

    /** Убрать предложения с секретами, остальное сохранить. */
    fun clean(text: String): String {
        if (text.isBlank()) return ""
        if (!hasSecret(text)) return text.trim()
        val kept = text.split(Regex("(?<=[.!?])\\s+"))
            .filterNot { hasSecret(it) }
        return kept.joinToString(" ").trim()
    }
}
