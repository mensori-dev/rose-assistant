package com.rose.assistant.data.memory

import android.content.Context

/**
 * Незакрытая сюжетная нить: о чём говорили, но не довели до конца.
 * «Ремонт на кухне», «ищу работу», «поссорились с братом».
 *
 * Счётчик возвратов нужен, чтобы Rose не зацикливалась: одна тема — один
 * возврат. Если не попала в настроение или повод слабый, тема закрывается
 * и Rose молчит, а не поднимает её в третий раз.
 */
data class StoryThread(
    val title: String,
    val isOpen: Boolean = true,
    val returns: Int = 0,
    val lastAt: Long = 0L,
    val note: String = "",
) {
    /** Пора закрыть: возвращались уже дважды. */
    fun exhausted(): Boolean = returns >= 2
}

/**
 * Локальное хранилище нитей. Текст в prefs, чтобы синхронизация с GitHub
 * могла слить чужие нити тем же разбором, что и файл memory/threads.md.
 */
class StoryThreadStore(context: Context) {

    private val prefs =
        context.getSharedPreferences("rose_threads", Context.MODE_PRIVATE)

    fun all(): List<StoryThread> = parse(prefs.getString(KEY_THREADS, "").orEmpty())

    fun open(): List<StoryThread> = all().filter { it.isOpen && !it.exhausted() }

    fun updatedAt(): Long = prefs.getLong(KEY_THREADS_AT, 0L)

    fun replaceAll(list: List<StoryThread>) {
        save(list)
    }

    /** Слить обновление одной нити: по названию без регистра. */
    fun upsert(thread: StoryThread) {
        val title = cleanTitle(thread.title) ?: return
        val current = all()
        val key = canon(title)
        val existing = current.firstOrNull { canon(it.title) == key }
        val merged = if (existing == null) {
            thread.copy(title = title, returns = thread.returns.coerceIn(0, 9))
        } else {
            existing.copy(
                isOpen = thread.isOpen && thread.returns < 2,
                returns = maxOf(existing.returns, thread.returns).coerceIn(0, 9),
                lastAt = maxOf(existing.lastAt, thread.lastAt),
                note = thread.note.ifBlank { existing.note }.take(160),
                title = title,
            )
        }
        val next = (current.filterNot { canon(it.title) == key } + merged)
            .sortedByDescending { it.lastAt }
            .take(MAX_THREADS)
        save(next)
    }

    /** Отметить возврат к теме. После второго возврата нить закрывается. */
    fun markReturn(title: String) {
        val key = canon(title)
        val current = all()
        val index = current.indexOfFirst { canon(it.title) == key }
        if (index < 0) return
        val item = current[index]
        val returns = item.returns + 1
        save(
            current.toMutableList().also {
                it[index] = item.copy(
                    returns = returns,
                    isOpen = returns < 2,
                    lastAt = System.currentTimeMillis(),
                )
            },
        )
    }

    fun clear() {
        prefs.edit()
            .remove(KEY_THREADS)
            .putLong(KEY_THREADS_AT, System.currentTimeMillis())
            .apply()
    }

    /** Короткий блок для промпта с жёсткими правилами возврата. */
    fun promptBlock(): String {
        val items = open().take(6)
        if (items.isEmpty()) return ""
        return buildString {
            append("Незакрытые сюжеты человека:\n")
            items.forEach { thread ->
                append("- ").append(thread.title)
                append(" (возвратов: ").append(thread.returns).append(")")
                if (thread.note.isNotBlank()) append(": ").append(thread.note)
                append('\n')
            }
            append(
                "Правила: одну тему поднимай один раз и только к месту. " +
                    "Не попала в настроение или повод слабый — закрой тему и молчи. " +
                    "Второй раз ту же тему не начинай.",
            )
        }
    }

    private fun save(list: List<StoryThread>) {
        prefs.edit()
            .putString(KEY_THREADS, render(list))
            .putLong(KEY_THREADS_AT, System.currentTimeMillis())
            .apply()
    }

    companion object {

        /** Нить не должна разрастаться: шесть открытых уже много. */
        const val MAX_THREADS = 30

        private const val KEY_THREADS = "threads"
        private const val KEY_THREADS_AT = "threads_updated_at"

        private val OPEN = Regex("^\\[open\\]\\s*(.+)$")
        private val CLOSED = Regex("^\\[closed\\]\\s*(.+)$")
        private val FIELD = Regex("\\s\\|\\s")

        fun canon(text: String): String =
            text.lowercase()
                .replace(Regex("[^а-яa-z0-9 ]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(80)

        private fun cleanTitle(raw: String): String? {
            val title = raw.replace(Regex("\\s+"), " ").trim().take(80)
            if (title.length < 3) return null
            val lower = title.lowercase()
            if (BANNED.any { lower.contains(it) }) return null
            if (LONG_DIGITS.containsMatchIn(title)) return null
            return title
        }

        /** Разбор строк формата `[open] тема | возвратов: 1 | дата | заметка`. */
        fun parse(text: String): List<StoryThread> = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("<!--") }
            .mapNotNull { line ->
                val body = line.removePrefix("- ").trim()
                val isOpen = when {
                    OPEN.matches(body) -> true
                    CLOSED.matches(body) -> false
                    else -> return@mapNotNull null
                }
                val parts = body.removePrefix("[open]").removePrefix("[closed]").trim()
                    .split(FIELD)
                val title = cleanTitle(parts.firstOrNull().orEmpty()) ?: return@mapNotNull null
                var returns = 0
                var lastAt = 0L
                var note = ""
                parts.drop(1).forEach { part ->
                    val lower = part.lowercase()
                    when {
                        lower.startsWith("возвратов") -> {
                            returns = Regex("\\d+").find(part)?.value?.toIntOrNull() ?: 0
                        }

                        DATE.matches(part) -> lastAt = parseDate(part)

                        else -> if (note.isBlank()) note = part.take(160)
                    }
                }
                StoryThread(title, isOpen && returns < 2, returns, lastAt, note)
            }
            .toList()

        fun render(list: List<StoryThread>): String = buildString {
            append("<!-- updated: ").append(System.currentTimeMillis()).append(" -->\n")
            append("# Сюжеты\n\n")
            list.forEach { thread ->
                append(if (thread.isOpen && !thread.exhausted()) "- [open] " else "- [closed] ")
                append(thread.title)
                append(" | возвратов: ").append(thread.returns)
                if (thread.lastAt > 0) append(" | ").append(formatDate(thread.lastAt))
                if (thread.note.isNotBlank()) append(" | ").append(thread.note)
                append('\n')
            }
        }

        /** Чужие нити дописываем, свои не теряем; по теме берём свежую запись. */
        fun merge(local: List<StoryThread>, remote: List<StoryThread>): List<StoryThread> {
            val result = LinkedHashMap<String, StoryThread>()
            local.forEach { result[canon(it.title)] = it }
            remote.forEach { item ->
                val key = canon(item.title)
                val mine = result[key]
                result[key] = when {
                    mine == null -> item
                    item.lastAt > mine.lastAt -> item.copy(returns = maxOf(item.returns, mine.returns))
                    mine.lastAt > item.lastAt -> mine.copy(returns = maxOf(item.returns, mine.returns))
                    else -> mine.copy(
                        isOpen = mine.isOpen && item.isOpen,
                        returns = maxOf(item.returns, mine.returns),
                        note = mine.note.ifBlank { item.note },
                    )
                }
            }
            return result.values.sortedByDescending { it.lastAt }.take(MAX_THREADS)
        }

        private val DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
        private val LONG_DIGITS = Regex("\\d{6,}")

        private val BANNED = listOf(
            "пароль", "пин-код", "пинкод", "токен", "ключ", "cvv", "cvc",
            "код из смс", "код подтверждения", "паспорт",
        )

        private fun formatDate(time: Long): String =
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(java.util.Date(time))

        private fun parseDate(text: String): Long = runCatching {
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .parse(text)?.time ?: 0L
        }.getOrDefault(0L)
    }
}
