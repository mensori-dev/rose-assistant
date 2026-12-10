package com.rose.assistant.data.self

import android.content.Context

/**
 * Разбор её собственных реплик. Не человека, не чата: только то, что Rose
 * сказала от первого лица. Если она повторила вкус несколько раз и с эмоцией,
 * он записывается. Одно «неплохо» вкусом не станет.
 */
object SelfAgent {

    /**
     * Пройтись по свежим репликам Rose. Возвращает число новых вкусов.
     * lively: сегодня живой вечер, можно второй вкус за сутки.
     */
    fun review(context: Context, replies: List<String>, lively: Boolean): Int {
        if (replies.isEmpty()) return 0
        val store = SelfStore(context)
        var added = 0
        replies.forEach { reply ->
            TasteRules.candidates(reply).forEach { candidate ->
                if (store.consider(candidate, lively)) added++
            }
        }
        return added
    }
}
