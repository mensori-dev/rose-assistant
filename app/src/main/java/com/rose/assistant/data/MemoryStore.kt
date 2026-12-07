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
        val current = facts()
        if (current.any { it.equals(clean, ignoreCase = true) }) return
        saveFacts((current + clean).takeLast(100))
    }

    fun removeFact(fact: String) {
        val clean = fact.trim()
        saveFacts(facts().filterNot { it.equals(clean, ignoreCase = true) })
    }

    fun clearFacts() = saveFacts(emptyList())

    fun clear() {
        prefs.edit().remove(KEY_FACTS).remove(KEY_SUMMARY).apply()
    }

    fun summary(): String = prefs.getString(KEY_SUMMARY, "").orEmpty().trim()

    fun setSummary(text: String) {
        prefs.edit().putString(KEY_SUMMARY, text.trim()).apply()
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
        prefs.edit().putString(KEY_FACTS, list.joinToString("\n")).apply()
    }

    private companion object {
        const val KEY_FACTS = "facts"
        const val KEY_SUMMARY = "summary"
    }
}
