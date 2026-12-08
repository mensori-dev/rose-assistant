package com.rose.assistant.data.notes

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import com.rose.assistant.data.local.RoseDb

/** Копилка дел в SQLite: список, галочки, удаление. */
class NoteStore(context: Context) {

    private val db = RoseDb(context.applicationContext)

    fun all(): List<Note> {
        db.readableDatabase.rawQuery(
            "SELECT * FROM notes ORDER BY done ASC, created_at DESC",
            null,
        ).use { cursor ->
            val result = ArrayList<Note>()
            while (cursor.moveToNext()) result += cursor.toNote()
            return result
        }
    }

    fun open(): List<Note> = all().filter { !it.done }

    fun countOpen(): Int {
        db.readableDatabase.rawQuery("SELECT COUNT(*) FROM notes WHERE done = 0", null).use { cursor ->
            return if (cursor.moveToNext()) cursor.getInt(0) else 0
        }
    }

    fun insert(text: String, createdAt: Long = System.currentTimeMillis()): Long {
        val values = ContentValues().apply {
            put("text", text.trim())
            put("done", 0)
            put("created_at", createdAt)
        }
        return db.writableDatabase.insert("notes", null, values)
    }

    fun setDone(id: Long, done: Boolean, at: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply {
            put("done", if (done) 1 else 0)
            if (done) put("done_at", at) else putNull("done_at")
        }
        db.writableDatabase.update("notes", values, "id = ?", arrayOf(id.toString()))
    }

    fun delete(id: Long) {
        db.writableDatabase.delete("notes", "id = ?", arrayOf(id.toString()))
    }

    fun deleteDone() {
        db.writableDatabase.delete("notes", "done = 1", null)
    }

    fun deleteAll() {
        db.writableDatabase.delete("notes", null, null)
    }

    private fun Cursor.toNote(): Note = Note(
        id = getLong(getColumnIndexOrThrow("id")),
        text = getString(getColumnIndexOrThrow("text")),
        done = getInt(getColumnIndexOrThrow("done")) == 1,
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
        doneAt = getLongOrNull("done_at"),
    )

    private fun Cursor.getLongOrNull(column: String): Long? {
        val index = getColumnIndexOrThrow(column)
        return if (isNull(index)) null else getLong(index)
    }
}
