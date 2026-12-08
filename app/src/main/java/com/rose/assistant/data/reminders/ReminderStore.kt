package com.rose.assistant.data.reminders

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import com.rose.assistant.data.local.RoseDb

/** Напоминания в SQLite: список, правки, перенос после срабатывания. */
class ReminderStore(context: Context) {

    private val db = RoseDb(context.applicationContext)

    fun all(): List<Reminder> {
        db.readableDatabase.rawQuery(
            "SELECT * FROM reminders ORDER BY at ASC",
            null,
        ).use { cursor ->
            val result = ArrayList<Reminder>()
            while (cursor.moveToNext()) result += cursor.toReminder()
            return result
        }
    }

    /** Только то, что ещё сработает: для экрана настроек. */
    fun upcoming(now: Long = System.currentTimeMillis()): List<Reminder> =
        all().filter { it.enabled && it.at > now }

    fun byId(id: Long): Reminder? {
        db.readableDatabase.rawQuery(
            "SELECT * FROM reminders WHERE id = ?",
            arrayOf(id.toString()),
        ).use { cursor ->
            return if (cursor.moveToNext()) cursor.toReminder() else null
        }
    }

    fun insert(reminder: Reminder): Long {
        val values = ContentValues().apply {
            put("text", reminder.text)
            put("at", reminder.at)
            put("repeat_rule", reminder.repeat)
            put("enabled", if (reminder.enabled) 1 else 0)
            put("created_at", reminder.createdAt)
        }
        return db.writableDatabase.insert("reminders", null, values)
    }

    fun setAt(id: Long, at: Long) {
        update(id, ContentValues().apply { put("at", at) })
    }

    fun setEnabled(id: Long, enabled: Boolean) {
        update(id, ContentValues().apply { put("enabled", if (enabled) 1 else 0) })
    }

    fun markFired(id: Long, at: Long) {
        update(id, ContentValues().apply { put("fired_at", at) })
    }

    fun delete(id: Long) {
        db.writableDatabase.delete("reminders", "id = ?", arrayOf(id.toString()))
    }

    fun deleteAll() {
        db.writableDatabase.delete("reminders", null, null)
    }

    private fun update(id: Long, values: ContentValues) {
        db.writableDatabase.update("reminders", values, "id = ?", arrayOf(id.toString()))
    }

    private fun Cursor.toReminder(): Reminder = Reminder(
        id = getLong(getColumnIndexOrThrow("id")),
        text = getString(getColumnIndexOrThrow("text")),
        at = getLong(getColumnIndexOrThrow("at")),
        repeat = getString(getColumnIndexOrThrow("repeat_rule")),
        enabled = getInt(getColumnIndexOrThrow("enabled")) == 1,
        firedAt = getLongOrNull("fired_at"),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
    )

    private fun Cursor.getLongOrNull(column: String): Long? {
        val index = getColumnIndexOrThrow(column)
        return if (isNull(index)) null else getLong(index)
    }
}
