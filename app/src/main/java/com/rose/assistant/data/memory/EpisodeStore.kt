package com.rose.assistant.data.memory

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import com.rose.assistant.data.local.RoseDb

/**
 * Дневник Rose по дням. Один день — одна короткая запись. Нужен, чтобы
 * «вчера обсуждали» было правдой, а не догадкой модели.
 */
class EpisodeStore(context: Context) {

    private val db = RoseDb(context.applicationContext)

    fun all(limit: Int = 60): List<Episode> {
        db.readableDatabase.rawQuery(
            "SELECT day, summary, created_at FROM episodes ORDER BY day DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { cursor ->
            val result = ArrayList<Episode>()
            while (cursor.moveToNext()) result += cursor.toEpisode()
            return result
        }
    }

    fun recent(limit: Int = 3): List<Episode> = all(limit)

    fun has(day: String): Boolean {
        db.readableDatabase.rawQuery(
            "SELECT 1 FROM episodes WHERE day = ? LIMIT 1",
            arrayOf(day),
        ).use { cursor ->
            return cursor.moveToNext()
        }
    }

    fun save(day: String, summary: String) {
        val clean = com.rose.assistant.data.SecretGuard.clean(
            summary.replace(Regex("\\s+"), " ").trim().take(600),
        )
        if (day.isBlank() || clean.isBlank()) return
        val values = ContentValues().apply {
            put("day", day)
            put("summary", clean)
            put("created_at", System.currentTimeMillis())
        }
        db.writableDatabase.insertWithOnConflict(
            "episodes",
            null,
            values,
            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun clear() {
        db.writableDatabase.delete("episodes", null, null)
    }

    private fun Cursor.toEpisode(): Episode = Episode(
        day = getString(getColumnIndexOrThrow("day")),
        summary = getString(getColumnIndexOrThrow("summary")),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
    )
}
