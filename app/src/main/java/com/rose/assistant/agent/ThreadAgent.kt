package com.rose.assistant.agent

import com.rose.assistant.api.ChatClient
import com.rose.assistant.api.ChatMessage
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.memory.StoryThread
import com.rose.assistant.data.memory.StoryThreadStore
import java.util.Locale

/**
 * Архивариус незакрытых сюжетов: раз в несколько сообщений смотрит, о чём
 * человек начал и не закончил, и обновляет счётчик возвратов.
 *
 * Модель не решает сама, что запомнить: секреты, диагнозы и слухи режутся
 * тем же фильтром, что и обычная память.
 */
class ThreadAgent(private val client: ChatClient = ChatClient()) {

    suspend fun update(
        settings: RoseSettings,
        conversation: List<ChatMessage>,
        known: List<StoryThread>,
        sessionId: String,
    ): List<StoryThread> {
        val dialogue = conversation.takeLast(16).joinToString("\n") { message ->
            val who = if (message.role == "user") "Человек" else "Rose"
            "$who: ${message.content.replace(Regex("\\s+"), " ").take(300)}"
        }.take(3600)
        if (dialogue.isBlank()) return emptyList()

        val prompt = buildString {
            appendLine("Ты ведёшь список незакрытых сюжетов Rose о хозяине. Ниже переписка.")
            appendLine("Сюжет — тема, которую человек начал и не закрыл: проблема, ожидание,")
            appendLine("план, конфликт, важное дело. Не бытовые мелочи и не болтовня.")
            appendLine("Правила:")
            appendLine("- Не больше двух сюжетов за раз, коротко, до 80 символов.")
            appendLine("- Новый сюжет: returns = 0. Если Rose снова подняла старую тему —")
            appendLine("  возьми её прежний счётчик и прибавь 1.")
            appendLine("- Тема решилась или потеряла смысл — status closed.")
            appendLine("- Одна тема живёт не дольше двух возвратов, дальше closed.")
            appendLine("- Нельзя: пароли, пин-коды, токены, ключи, номера карт, коды из смс,")
            appendLine("  диагнозы, интимные подробности, слухи и догадки.")
            if (known.isNotEmpty()) {
                appendLine("Уже известно:")
                known.take(12).forEach {
                    appendLine(
                        "- ${it.title} | ${if (it.isOpen) "open" else "closed"} | " +
                            "returns: ${it.returns} | ${it.note.take(80)}",
                    )
                }
            }
            appendLine(
                "Верни ровно JSON без markdown: " +
                    "{\"threads\":[{\"title\":\"...\",\"status\":\"open|closed\"," +
                    "\"returns\":0,\"note\":\"...\"}]}",
            )
            appendLine("Если ничего не меняется, верни {\"threads\":[]}.")
            appendLine("Переписка:")
            appendLine(dialogue)
        }
        val raw = try {
            client.complete(
                settings = settings.copy(personality = THREAD_PERSONALITY),
                history = listOf(ChatMessage(role = "user", content = prompt)),
                sessionId = sessionId,
                capabilities = null,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return emptyList()
        }
        return parse(raw)
    }

    /** Разбор ответа модели: объекты в массиве, даже если вокруг есть текст. */
    fun parse(raw: String): List<StoryThread> {
        val start = raw.indexOf('[')
        val end = raw.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        val body = raw.substring(start + 1, end)
        return OBJECT.findAll(body).mapNotNull { match ->
            val block = match.value
            val title = string(block, "title") ?: return@mapNotNull null
            val clean = title.replace(Regex("\\s+"), " ").trim().take(80)
            if (clean.length < 3) return@mapNotNull null
            val lower = clean.lowercase(Locale.ROOT)
            if (BANNED.any { lower.contains(it) }) return@mapNotNull null
            if (LONG_DIGITS.containsMatchIn(clean)) return@mapNotNull null
            val status = string(block, "status").orEmpty().lowercase(Locale.ROOT)
            val returns = number(block, "returns").coerceIn(0, 2)
            StoryThread(
                title = clean,
                isOpen = status != "closed" && returns < 2,
                returns = returns,
                lastAt = System.currentTimeMillis(),
                note = string(block, "note").orEmpty().take(160),
            )
        }.take(2).toList()
    }

    /** Применить обновления к локальному хранилищу. */
    fun apply(store: StoryThreadStore, items: List<StoryThread>) {
        items.forEach { store.upsert(it) }
    }

    private fun string(block: String, key: String): String? {
        val match = Regex("\"" + key + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
            .find(block) ?: return null
        return match.groupValues[1]
            .replace("\\\"", "\"")
            .replace("\\n", " ")
            .replace("\\\\", "\\")
            .takeIf { it.isNotBlank() }
    }

    private fun number(block: String, key: String): Int =
        Regex("\"" + key + "\"\\s*:\\s*(\\d+)").find(block)
            ?.groupValues?.get(1)?.toIntOrNull() ?: 0

    private companion object {
        val OBJECT = Regex("\\{[^{}]*\\}")
        val LONG_DIGITS = Regex("\\d{6,}")
        val BANNED = listOf(
            "пароль", "пин-код", "пинкод", "токен", "ключ", "cvv", "cvc",
            "код из смс", "код подтверждения", "паспорт", "диагноз",
        )
        const val THREAD_PERSONALITY =
            "Ты аккуратный архивариус. Отвечаешь только JSON, без пояснений."
    }
}
