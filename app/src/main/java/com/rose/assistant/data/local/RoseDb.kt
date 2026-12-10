package com.rose.assistant.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class RoseDb(context: Context) : SQLiteOpenHelper(context, "rose.db", null, 9) {

    private fun createChatTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS chat_messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                from_user INTEGER NOT NULL,
                text TEXT NOT NULL,
                image TEXT,
                kind TEXT,
                payload TEXT,
                created_at INTEGER NOT NULL,
                reaction TEXT,
                attachments TEXT
            )
            """.trimIndent(),
        )
    }

    /** Сценарии и тихий журнал уведомлений: на них держится обход. */
    private fun createWatchTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS scenarios (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                type TEXT NOT NULL DEFAULT 'inbox',
                task TEXT NOT NULL DEFAULT '',
                steps TEXT NOT NULL DEFAULT '',
                enabled INTEGER NOT NULL DEFAULT 0,
                interval_minutes INTEGER NOT NULL DEFAULT 30,
                window_start INTEGER NOT NULL DEFAULT 540,
                window_end INTEGER NOT NULL DEFAULT 1320,
                deep_pass INTEGER NOT NULL DEFAULT 0,
                last_run_at INTEGER,
                next_run_at INTEGER,
                last_status TEXT NOT NULL DEFAULT '',
                last_result TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS inbox_events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                package TEXT NOT NULL,
                app_label TEXT NOT NULL DEFAULT '',
                title TEXT NOT NULL,
                text TEXT NOT NULL,
                posted_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_inbox_posted ON inbox_events(posted_at)")
    }

    /** Напоминания и будильники: одна таблица на всё, что говорит само. */
    private fun createRemindersTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS reminders (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                text TEXT NOT NULL,
                at INTEGER NOT NULL,
                repeat_rule TEXT NOT NULL DEFAULT 'none',
                enabled INTEGER NOT NULL DEFAULT 1,
                fired_at INTEGER,
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_reminders_at ON reminders(at)")
    }

    /** Копилка дел: «запиши: позвонить сантехнику». Не память-факты. */
    private fun createNotesTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS notes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                text TEXT NOT NULL,
                done INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                done_at INTEGER
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_notes_done ON notes(done)")
    }

    /** Дневник: короткий итог дня, чтобы Rose помнила, что было вчера. */
    private fun createEpisodesTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS episodes (
                day TEXT PRIMARY KEY,
                summary TEXT NOT NULL,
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
        createWatchTables(db)
        createRemindersTable(db)
        createNotesTable(db)
        createEpisodesTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createChatTable(db)
        if (oldVersion == 2) {
            addColumnIfMissing(db, "chat_messages", "image", "TEXT")
        }
        if (oldVersion < 4) {
            addColumnIfMissing(db, "chat_messages", "image", "TEXT")
            addColumnIfMissing(db, "chat_messages", "kind", "TEXT")
            addColumnIfMissing(db, "chat_messages", "payload", "TEXT")
            createWatchTables(db)
        }
        if (oldVersion < 5) createRemindersTable(db)
        if (oldVersion < 6) createNotesTable(db)
        if (oldVersion < 7) createEpisodesTable(db)
        if (oldVersion < 8) addColumnIfMissing(db, "chat_messages", "reaction", "TEXT")
        if (oldVersion < 9) addColumnIfMissing(db, "chat_messages", "attachments", "TEXT")
    }

    /** ALTER без падения, если колонка уже есть (свежая установка). */
    private fun addColumnIfMissing(db: SQLiteDatabase, table: String, column: String, type: String) {
        val exists = db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            var found = false
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIndex >= 0 && cursor.getString(nameIndex) == column) {
                    found = true
                    break
                }
            }
            found
        }
        if (!exists) db.execSQL("ALTER TABLE $table ADD COLUMN $column $type")
    }
}
