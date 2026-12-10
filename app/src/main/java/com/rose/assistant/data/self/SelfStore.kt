package com.rose.assistant.data.self

import android.content.Context
import com.rose.assistant.CrashLog
import org.json.JSONArray
import org.json.JSONObject

/**
 * Вкусы Rose и её канон.
 *
 * Канон (имя, рубиновый цвет, голос, темперамент) лежит в assets и не меняется
 * сам. Вкусы растут по-человечески: из её собственных реплик, через
 * [TasteRules], без команды «полюби X».
 *
 * Всё хранится на телефоне. В GitHub уходит только нечувствительное, и только
 * когда человек сам включает синхронизацию памяти.
 */
class SelfStore(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    data class Taste(
        val id: Long,
        val theme: String,
        /** like или dislike. */
        val kind: String,
        /** self (сама решила) или owner (человек сказал). */
        val source: String,
        val createdAt: Long,
        val lastAt: Long,
        val pinned: Boolean,
    )

    fun tastes(): List<Taste> {
        val raw = prefs.getString(KEY_TASTES, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Taste>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            out += Taste(
                id = item.optLong("id"),
                theme = item.optString("theme"),
                kind = item.optString("kind", "like"),
                source = item.optString("source", "self"),
                createdAt = item.optLong("created"),
                lastAt = item.optLong("last"),
                pinned = item.optBoolean("pinned"),
            )
        }
        return out
    }

    /** Живые вкусы: закреплённые и те, что вспоминали за последние два месяца. */
    fun active(now: Long = System.currentTimeMillis()): List<Taste> =
        tastes().filter { it.pinned || !TasteRules.faded(it.lastAt, now) }

    @Synchronized
    fun consider(candidate: TasteRules.Candidate, lively: Boolean): Boolean {
        val now = System.currentTimeMillis()
        val existing = active(now).firstOrNull { TasteRules.sameTheme(it.theme, candidate.theme) }
        if (existing != null) {
            // Она снова об этом сказала: вкус свежеет, но новый не появляется.
            saveTastes(
                tastes().map {
                    if (it.id == existing.id) it.copy(lastAt = now) else it
                },
            )
            return false
        }

        val pending = pending()
        val current = pending.firstOrNull {
            it.theme == candidate.theme && it.kind == candidate.kind
        }?.copy(
            count = pending.first { it.theme == candidate.theme && it.kind == candidate.kind }.count + 1,
            emotional = pending.first { it.theme == candidate.theme && it.kind == candidate.kind }
                .emotional || candidate.emotional,
            lastAt = now,
        ) ?: Pending(candidate.theme, candidate.kind, 1, candidate.emotional, now, now)

        val next = pending.filterNot {
            it.theme == candidate.theme && it.kind == candidate.kind
        } + current
        // Старые недозревшие темы не тащим месяцами.
        val freshPending = next.filter { now - it.lastAt < PENDING_MS }
        savePending(freshPending)

        if (!TasteRules.ready(current.count, current.emotional)) return false
        if (!canAdd(now, lively)) return false

        val taste = Taste(
            id = now,
            theme = current.theme,
            kind = current.kind,
            source = "self",
            createdAt = now,
            lastAt = now,
            pinned = false,
        )
        saveTastes(tastes() + taste)
        savePending(freshPending.filterNot {
            it.theme == candidate.theme && it.kind == candidate.kind
        })
        prefs.edit()
            .putLong(KEY_LAST_NEW, now)
            .putString(KEY_NEW_LOG, newLog(now))
            .apply()
        CrashLog.write("taste", "новый вкус: ${taste.kind} ${taste.theme}")
        return true
    }

    /** Человек может закрепить вкус или убрать его совсем. */
    fun pin(id: Long, pinned: Boolean) {
        saveTastes(tastes().map { if (it.id == id) it.copy(pinned = pinned) else it })
    }

    fun remove(id: Long) {
        saveTastes(tastes().filterNot { it.id == id })
    }

    /** Блок для промпта: коротко, только живые вкусы. */
    fun promptBlock(now: Long = System.currentTimeMillis()): String {
        val items = active(now)
        if (items.isEmpty()) return ""
        val likes = items.filter { it.kind == "like" }.map { it.theme }.distinct().take(8)
        val dislikes = items.filter { it.kind == "dislike" }.map { it.theme }.distinct().take(8)
        val parts = ArrayList<String>()
        if (likes.isNotEmpty()) parts += "любишь: " + likes.joinToString(", ")
        if (dislikes.isNotEmpty()) parts += "не любишь: " + dislikes.joinToString(", ")
        if (parts.isEmpty()) return ""
        return "Твои вкусы, которые сложились сами. Вспоминай их к месту и редко, " +
            "не перечисляй без повода:\n" + parts.joinToString("; ") + "."
    }

    /** Содержимое memory/rose.md для синхронизации. */
    fun renderMarkdown(now: Long = System.currentTimeMillis()): String = buildString {
        append("# Rose\n\n")
        append(canon().trim()).append("\n\n")
        val items = active(now)
        append("## Вкусы\n\n")
        if (items.isEmpty()) {
            append("Пока пусто.\n")
        } else {
            items.forEach { taste ->
                val mark = if (taste.kind == "like") "любит" else "не любит"
                val source = if (taste.pinned) ", закреплено" else ""
                append("- $mark: ${taste.theme} ($source её выбор)\n")
            }
        }
    }

    /** Канон из assets: имя, цвет, голос, характер. */
    fun canon(): String {
        canonText?.let { return it }
        val text = runCatching {
            app.assets.open("knowledge/rose.md").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault("")
        canonText = text
        return text
    }

    private fun canAdd(now: Long, lively: Boolean): Boolean {
        val last = prefs.getLong(KEY_LAST_NEW, 0L)
        if (last <= 0L) return true
        if (now - last >= RATE_MS) return true
        // Живой вечер: второй вкус за сутки, но не больше.
        if (!lively) return false
        return recentNewCount(now) < 2
    }

    private fun recentNewCount(now: Long): Int {
        val raw = prefs.getString(KEY_NEW_LOG, null) ?: return 0
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return 0
        return (0 until array.length()).count { index ->
            val at = array.optLong(index)
            at > 0 && now - at < DAY_MS
        }
    }

    private fun newLog(now: Long): String {
        val raw = prefs.getString(KEY_NEW_LOG, null)
        val array = runCatching { JSONArray(raw ?: "[]") }.getOrDefault(JSONArray())
        val items = (0 until array.length()).mapNotNull { array.optLong(it).takeIf { it > 0 } }
        val fresh = (items + now).filter { now - it < DAY_MS }
        val out = JSONArray()
        fresh.forEach { out.put(it) }
        return out.toString()
    }

    private fun pending(): List<Pending> {
        val raw = prefs.getString(KEY_PENDING, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Pending>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            out += Pending(
                theme = item.optString("theme"),
                kind = item.optString("kind", "like"),
                count = item.optInt("count"),
                emotional = item.optBoolean("emotional"),
                firstAt = item.optLong("first"),
                lastAt = item.optLong("last"),
            )
        }
        return out
    }

    private fun savePending(items: List<Pending>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("theme", item.theme)
                    .put("kind", item.kind)
                    .put("count", item.count)
                    .put("emotional", item.emotional)
                    .put("first", item.firstAt)
                    .put("last", item.lastAt),
            )
        }
        prefs.edit().putString(KEY_PENDING, array.toString()).apply()
    }

    private fun saveTastes(items: List<Taste>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("theme", item.theme)
                    .put("kind", item.kind)
                    .put("source", item.source)
                    .put("created", item.createdAt)
                    .put("last", item.lastAt)
                    .put("pinned", item.pinned),
            )
        }
        prefs.edit().putString(KEY_TASTES, array.toString()).apply()
    }

    private data class Pending(
        val theme: String,
        val kind: String,
        val count: Int,
        val emotional: Boolean,
        val firstAt: Long,
        val lastAt: Long,
    )

    private companion object {
        const val PREFS = "rose_self"
        const val KEY_TASTES = "tastes"
        const val KEY_PENDING = "pending"
        const val KEY_LAST_NEW = "last_new"
        const val KEY_NEW_LOG = "new_log"
        /** Один новый вкус за 48 часов, в живой вечер можно второй. */
        const val RATE_MS = 48L * 60 * 60_000L
        const val DAY_MS = 24L * 60 * 60_000L
        /** Недозревшая тема живёт месяц. */
        const val PENDING_MS = 30L * DAY_MS

        @Volatile
        private var canonText: String? = null
    }
}
