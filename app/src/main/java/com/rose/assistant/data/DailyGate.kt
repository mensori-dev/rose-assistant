package com.rose.assistant.data

import android.content.Context
import java.time.LocalDate

/**
 * Одна утренняя и одна вечерняя весть в день. Без этого Rose при каждом
 * открытии приложения здоровалась бы заново.
 */
object DailyGate {

    private const val PREFS = "rose_daily"
    private const val KEY_MORNING = "morning_day"
    private const val KEY_EVENING = "evening_day"

    fun wasSentToday(context: Context, evening: Boolean): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = if (evening) KEY_EVENING else KEY_MORNING
        return prefs.getString(key, "") == LocalDate.now().toString()
    }

    fun markSent(context: Context, evening: Boolean) {
        val key = if (evening) KEY_EVENING else KEY_MORNING
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(key, LocalDate.now().toString())
            .apply()
    }
}
