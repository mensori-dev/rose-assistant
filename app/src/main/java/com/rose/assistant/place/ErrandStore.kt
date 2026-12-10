package com.rose.assistant.place

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Поручения в местной памяти телефона. Храним текст, категорию и когда уже
 * напоминали, чтобы не повторять одно и то же каждый раз, когда проходишь
 * мимо аптеки.
 */
class ErrandStore(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    data class Errand(
        val id: Long,
        val title: String,
        val category: String,
        val createdAt: Long,
        val done: Boolean,
        val remindedAt: Long,
    )

    @Synchronized
    fun all(): List<Errand> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Errand>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            out += Errand(
                id = item.optLong("id"),
                title = item.optString("title"),
                category = item.optString("category"),
                createdAt = item.optLong("created"),
                done = item.optBoolean("done"),
                remindedAt = item.optLong("reminded"),
            )
        }
        return out
    }

    fun open(): List<Errand> = all().filter { !it.done }

    /**
     * Записать поручение. Повтор той же фразы не плодит дубли: человек может
     * сказать «надо в аптеку» дважды, а дело одно.
     */
    @Synchronized
    fun add(title: String, category: String): Boolean {
        val clean = title.trim()
        if (clean.isBlank()) return false
        val items = all().toMutableList()
        if (items.any { !it.done && it.category == category && it.title == clean }) {
            return false
        }
        items += Errand(
            id = System.currentTimeMillis(),
            title = clean,
            category = category,
            createdAt = System.currentTimeMillis(),
            done = false,
            remindedAt = 0L,
        )
        save(items.takeLast(60))
        return true
    }

    @Synchronized
    fun markDone(id: Long) {
        save(all().map { if (it.id == id) it.copy(done = true) else it })
    }

    /** «Позже»: не трогаем поручение шесть часов. */
    @Synchronized
    fun postpone(id: Long) {
        save(all().map { if (it.id == id) it.copy(remindedAt = System.currentTimeMillis()) else it })
    }

    /**
     * Поручение, о котором стоит напомнить рядом с местом этой категории.
     * Одно и то же не чаще раза в шесть часов.
     */
    @Synchronized
    fun nearby(category: String): Errand? {
        val now = System.currentTimeMillis()
        val errand = all().firstOrNull {
            !it.done && it.category == category && now - it.remindedAt > REPEAT_MS
        } ?: return null
        save(all().map { if (it.id == errand.id) it.copy(remindedAt = now) else it })
        return errand
    }

    @Synchronized
    fun remove(id: Long) {
        save(all().filterNot { it.id == id })
    }

    private fun save(items: List<Errand>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("category", item.category)
                    .put("created", item.createdAt)
                    .put("done", item.done)
                    .put("reminded", item.remindedAt),
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val PREFS = "rose_errands"
        const val KEY = "items"
        /** Не чаще раза в шесть часов про одно и то же место. */
        const val REPEAT_MS = 6 * 60 * 60_000L
    }
}
