package com.rose.assistant.inbox

import android.content.ContentValues
import android.content.Context
import com.rose.assistant.data.local.RoseDb

data class InboxEvent(
    val id: Long,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postedAt: Long,
)

/**
 * Тихий журнал входящих уведомлений из приложений, которые человек выбрал.
 * Нужен обходу: отчёт строится по событиям с прошлой проверки.
 */
class InboxLog(context: Context) {

    private val db = RoseDb(context.applicationContext)

    fun log(
        packageName: String,
        appLabel: String,
        title: String,
        text: String,
        at: Long = System.currentTimeMillis(),
    ) {
        val values = ContentValues().apply {
            put("package", packageName)
            put("app_label", appLabel)
            put("title", title.take(200))
            put("text", text.take(500))
            put("posted_at", at)
        }
        db.writableDatabase.insert("inbox_events", null, values)
        // Не даём журналу расти: обходу хватает недели.
        val cutoff = at - RETENTION_MS
        db.writableDatabase.delete("inbox_events", "posted_at < ?", arrayOf(cutoff.toString()))
    }

    fun since(
        since: Long,
        until: Long = System.currentTimeMillis(),
        packages: Set<String> = emptySet(),
        limit: Int = 40,
    ): List<InboxEvent> {
        val filter = if (packages.isEmpty()) {
            ""
        } else {
            " AND package IN (" + packages.joinToString(",") { "?" } + ")"
        }
        val args = ArrayList<String>(4 + packages.size)
        args += since.toString()
        args += until.toString()
        args += packages
        args += limit.toString()
        db.readableDatabase.rawQuery(
            "SELECT * FROM inbox_events WHERE posted_at > ? AND posted_at <= ?$filter " +
                "ORDER BY posted_at DESC LIMIT ?",
            args.toTypedArray(),
        ).use { cursor ->
            val result = ArrayList<InboxEvent>()
            while (cursor.moveToNext()) {
                result += InboxEvent(
                    id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                    packageName = cursor.getString(cursor.getColumnIndexOrThrow("package")),
                    appLabel = cursor.getString(cursor.getColumnIndexOrThrow("app_label")),
                    title = cursor.getString(cursor.getColumnIndexOrThrow("title")),
                    text = cursor.getString(cursor.getColumnIndexOrThrow("text")),
                    postedAt = cursor.getLong(cursor.getColumnIndexOrThrow("posted_at")),
                )
            }
            result.reverse()
            return result
        }
    }

    private companion object {
        const val RETENTION_MS = 7L * 24 * 60 * 60 * 1000
    }
}
