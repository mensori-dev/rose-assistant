package com.rose.assistant.data.reminders

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Как часто повторять напоминание. */
object ReminderRepeat {
    const val NONE = "none"
    const val DAILY = "daily"
    const val WEEKDAYS = "weekdays"

    fun label(rule: String): String = when (rule) {
        DAILY -> "каждый день"
        WEEKDAYS -> "по будням"
        else -> "один раз"
    }
}

/**
 * Напоминание: текст, ближайшее срабатывание и правило повтора. Время хранится
 * как ближайший запуск, после срабатывания повтор передвигается вперёд.
 */
data class Reminder(
    val id: Long = 0,
    val text: String,
    val at: Long,
    val repeat: String = ReminderRepeat.NONE,
    val enabled: Boolean = true,
    val firedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    /** «сегодня в 18:30», «каждый день в 08:00», «завтра в 09:00». */
    fun label(now: Long = System.currentTimeMillis()): String =
        TimeParser.describe(at, repeat, now)

    fun shortTime(): String =
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))
}
