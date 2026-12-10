package com.rose.assistant.data

import android.content.Context

/**
 * Маленькая локальная память Rose между сессиями: факты, которые человек
 * просит запомнить, и краткое резюме. Никуда не уходит.
 */
class MemoryStore(context: Context) {

    private val prefs = context.getSharedPreferences("rose_memory", Context.MODE_PRIVATE)

    fun facts(): List<String> =
        prefs.getString(KEY_FACTS, "").orEmpty()
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toList()

    fun addFact(fact: String) {
        val clean = fact.replace(Regex("\\s+"), " ").trim().take(200)
        if (clean.isBlank()) return
        // Пароли, коды из смс, токены и номера карт в память не пишем.
        if (SecretGuard.hasSecret(clean)) return
        val current = facts()
        if (current.any { it.equals(clean, ignoreCase = true) }) return
        saveFacts((current + clean).takeLast(100))
    }

    /** Заменить список целиком: нужен синхронизации, чтобы слить чужие факты. */
    fun replaceFacts(list: List<String>) {
        val clean = list
            .map { it.replace(Regex("\\s+"), " ").trim().take(200) }
            .filter { it.isNotBlank() && !SecretGuard.hasSecret(it) }
            .distinctBy { it.lowercase() }
            .takeLast(100)
        saveFacts(clean)
    }

    fun removeFact(fact: String) {
        val clean = fact.trim()
        saveFacts(facts().filterNot { it.equals(clean, ignoreCase = true) })
    }

    fun clearFacts() = saveFacts(emptyList())

    fun clear() {
        val now = System.currentTimeMillis()
        prefs.edit()
            .remove(KEY_FACTS)
            .remove(KEY_SUMMARY)
            .putLong(KEY_FACTS_AT, now)
            .putLong(KEY_SUMMARY_AT, now)
            .apply()
    }

    /** Когда факты менялись локально: нужно, чтобы не затереть свежие своим. */
    fun factsUpdatedAt(): Long = prefs.getLong(KEY_FACTS_AT, 0L)

    fun summary(): String = prefs.getString(KEY_SUMMARY, "").orEmpty().trim()

    /** Когда резюме менялось локально: по этому времени решаем, чьё свежее. */
    fun summaryUpdatedAt(): Long = prefs.getLong(KEY_SUMMARY_AT, 0L)

    fun setSummary(text: String) {
        prefs.edit()
            .putString(KEY_SUMMARY, text.trim())
            .putLong(KEY_SUMMARY_AT, System.currentTimeMillis())
            .apply()
    }

    /** Поставить резюме с чужой датой: после чтения из GitHub. */
    fun replaceSummary(text: String, updatedAt: Long) {
        prefs.edit()
            .putString(KEY_SUMMARY, text.trim())
            .putLong(KEY_SUMMARY_AT, updatedAt)
            .apply()
    }

    fun promptBlock(): String {
        val facts = facts()
        val summary = summary()
        if (facts.isEmpty() && summary.isBlank()) return ""
        return buildString {
            append("Ты помнишь о хозяине и прошлых сессиях. Используй это, если уместно, ")
            append("но не пересказывай без вопроса.\n")
            if (facts.isNotEmpty()) {
                append("Факты:\n")
                facts.take(40).forEach { append("- ").append(it).append('\n') }
            }
            if (summary.isNotBlank()) {
                append("Резюме прошлого:\n").append(summary.take(1200)).append('\n')
            }
        }.trim()
    }

    private fun saveFacts(list: List<String>) {
        prefs.edit()
            .putString(KEY_FACTS, list.joinToString("\n"))
            .putLong(KEY_FACTS_AT, System.currentTimeMillis())
            .apply()
    }

    private companion object {
        const val KEY_FACTS = "facts"
        const val KEY_FACTS_AT = "facts_updated_at"
        const val KEY_SUMMARY = "summary"
        const val KEY_SUMMARY_AT = "summary_updated_at"
    }
}
