package com.rose.assistant.data

import android.content.ContentValues
import android.content.Context
import com.rose.assistant.data.local.RoseDb

data class ChatRow(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val createdAt: Long,
    val image: String? = null,
    /** "report" рисуется карточкой обхода, остальное обычный пузырь. */
    val kind: String? = null,
    val payload: String? = null,
)

/**
 * Личная переписка с Rose. Отдельная от переписки с лидами:
 * здесь только диалог хозяина и ассистента.
 */
class ChatRepository(context: Context) {

    private val db = RoseDb(context.applicationContext)

    fun load(limit: Int = 300): List<ChatRow> {
        db.readableDatabase.rawQuery(
            "SELECT * FROM chat_messages ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { cursor ->
            val result = ArrayList<ChatRow>()
            while (cursor.moveToNext()) {
                result += ChatRow(
                    id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                    fromUser = cursor.getInt(cursor.getColumnIndexOrThrow("from_user")) == 1,
                    text = cursor.getString(cursor.getColumnIndexOrThrow("text")),
                    createdAt = cursor.getLong(cursor.getColumnIndexOrThrow("created_at")),
                    image = cursor.getString(cursor.getColumnIndex("image")),
                    kind = cursor.getString(cursor.getColumnIndex("kind")),
                    payload = cursor.getString(cursor.getColumnIndex("payload")),
                )
            }
            result.reverse()
            return result
        }
    }

    fun insert(
        fromUser: Boolean,
        text: String,
        image: String? = null,
        kind: String? = null,
        payload: String? = null,
    ): ChatRow {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("from_user", if (fromUser) 1 else 0)
            put("text", text)
            put("image", image)
            put("kind", kind)
            put("payload", payload)
            put("created_at", now)
        }
        val id = db.writableDatabase.insert("chat_messages", null, values)
        return ChatRow(
            id = id,
            fromUser = fromUser,
            text = text,
            createdAt = now,
            image = image,
            kind = kind,
            payload = payload,
        )
    }
}
