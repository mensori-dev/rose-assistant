package com.rose.assistant.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class RoseDb(context: Context) : SQLiteOpenHelper(context, "rose.db", null, 3) {

    private fun createChatTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS chat_messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                from_user INTEGER NOT NULL,
                text TEXT NOT NULL,
                image TEXT,
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE leads (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                channel TEXT NOT NULL DEFAULT 'wa',
                phone TEXT,
                vk_ref TEXT,
                niche TEXT NOT NULL DEFAULT '',
                city TEXT NOT NULL DEFAULT '',
                address TEXT NOT NULL DEFAULT '',
                site TEXT NOT NULL DEFAULT '',
                status TEXT NOT NULL DEFAULT 'new',
                notes TEXT NOT NULL DEFAULT '',
                source TEXT NOT NULL DEFAULT '',
                last_out_at INTEGER,
                last_in_at INTEGER,
                next_follow_up_at INTEGER,
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_leads_status ON leads(status)")
        db.execSQL("CREATE INDEX idx_leads_phone ON leads(phone)")

        db.execSQL(
            """
            CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                lead_id INTEGER NOT NULL,
                direction TEXT NOT NULL,
                text TEXT NOT NULL,
                channel TEXT NOT NULL DEFAULT 'wa',
                created_at INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'sent'
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_messages_lead ON messages(lead_id)")

        db.execSQL(
            """
            CREATE TABLE batches (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                day TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'planned'
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE batch_items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                batch_id INTEGER NOT NULL,
                lead_id INTEGER NOT NULL,
                text TEXT NOT NULL,
                status TEXT NOT NULL DEFAULT 'pending',
                sent_at INTEGER
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_batch_items_batch ON batch_items(batch_id)")

        db.execSQL(
            """
            CREATE TABLE approvals (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                lead_id INTEGER NOT NULL,
                draft TEXT NOT NULL,
                reason TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'pending'
            )
            """.trimIndent(),
        )

        createChatTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createChatTable(db)
        if (oldVersion == 2) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN image TEXT")
        }
    }
}
