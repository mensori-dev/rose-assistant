package com.rose.assistant.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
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
    /** Эмодзи-реакция на сообщение, если человек её поставил. */
    val reaction: String? = null,
    /** Все вложения сообщения: фото и текстовые файлы. */
    val attachments: List<ChatAttachment> = emptyList(),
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
            while (cursor.moveToNext()) result += cursor.toRow()
            result.reverse()
            return result
        }
    }

    /** Последнее сообщение: нужно, чтобы не писать в чат одно и то же дважды. */
    fun last(): ChatRow? = db.readableDatabase.rawQuery(
        "SELECT * FROM chat_messages ORDER BY id DESC LIMIT 1",
        null,
    ).use { cursor -> if (cursor.moveToFirst()) cursor.toRow() else null }

    /** Сообщения с отметки времени: для дневника по дням. */    fun loadSince(from: Long, limit: Int = 1500): List<ChatRow> {
        db.readableDatabase.rawQuery(
            "SELECT * FROM chat_messages WHERE created_at >= ? ORDER BY id ASC LIMIT ?",
            arrayOf(from.toString(), limit.toString()),
        ).use { cursor ->
            val result = ArrayList<ChatRow>()
            while (cursor.moveToNext()) result += cursor.toRow()
            return result
        }
    }

    fun insert(
        fromUser: Boolean,
        text: String,
        image: String? = null,
        kind: String? = null,
        payload: String? = null,
        attachments: List<ChatAttachment> = emptyList(),
    ): ChatRow {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("from_user", if (fromUser) 1 else 0)
            put("text", text)
            put("image", image)
            put("kind", kind)
            put("payload", payload)
            put("created_at", now)
            if (attachments.isNotEmpty()) {
                put("attachments", AttachmentCodec.encode(attachments))
            }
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
            attachments = attachments,
        )
    }

    private fun Cursor.toRow(): ChatRow {
        val image = getString(getColumnIndex("image"))
        val index = getColumnIndex("attachments")
        val stored = if (index >= 0) getString(index) else null
        val decoded = AttachmentCodec.decode(stored)
        return ChatRow(
            id = getLong(getColumnIndexOrThrow("id")),
            fromUser = getInt(getColumnIndexOrThrow("from_user")) == 1,
            text = getString(getColumnIndexOrThrow("text")),
            createdAt = getLong(getColumnIndexOrThrow("created_at")),
            image = image,
            kind = getString(getColumnIndex("kind")),
            payload = getString(getColumnIndex("payload")),
            reaction = getString(getColumnIndex("reaction")),
            // Старые сообщения писали одно фото в image: показываем его как вложение.
            attachments = decoded.ifEmpty {
                if (image.isNullOrBlank()) {
                    emptyList()
                } else {
                    listOf(ChatAttachment(AttachmentKind.IMAGE, image, image))
                }
            },
        )
    }

    fun setReaction(id: Long, reaction: String?) {
        val values = ContentValues().apply {
            if (reaction.isNullOrBlank()) putNull("reaction") else put("reaction", reaction)
        }
        db.writableDatabase.update("chat_messages", values, "id = ?", arrayOf(id.toString()))
    }
}
