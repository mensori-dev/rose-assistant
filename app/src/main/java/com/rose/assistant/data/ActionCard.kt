package com.rose.assistant.data

import org.json.JSONObject

/**
 * Действие, которое Rose уже выполнила, и куда за ним сходить.
 *
 * В ленте это компактная карточка под ответом: «Таймер 5:00», «Заметка:
 * корм коту». Кнопка ведёт туда, где действие живёт: часы, заметки,
 * напоминания. Само действие к этому моменту уже сделано, карточка не
 * спрашивает разрешения, а показывает результат.
 */
data class ActionCard(
    /** timer, alarm, note, reminder. */
    val type: String,
    /** Человеческая подпись: «Таймер 5:00». */
    val label: String,
    /** Куда открыть: clock, notes, reminders. */
    val target: String,
) {
    fun encode(): String = JSONObject()
        .put("type", type)
        .put("label", label)
        .put("target", target)
        .toString()

    companion object {
        fun decode(payload: String?): ActionCard? {
            if (payload.isNullOrBlank()) return null
            return runCatching {
                val json = JSONObject(payload)
                ActionCard(
                    type = json.optString("type"),
                    label = json.optString("label"),
                    target = json.optString("target"),
                ).takeIf { it.label.isNotBlank() }
            }.getOrNull()
        }
    }
}
