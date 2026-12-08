package com.rose.assistant.agent

import com.rose.assistant.api.ChatClient
import com.rose.assistant.api.ChatMessage
import com.rose.assistant.data.RoseSettings
import java.util.Locale

/**
 * Память сама: раз в несколько сообщений тихо вытаскивает из разговора
 * устойчивые факты о человеке. Это не пересказ переписки, а короткие
 * утверждения вроде «работает на кворке» или «любит кофе без сахара».
 */
class MemoryAgent(private val client: ChatClient = ChatClient()) {

    suspend fun extract(
        settings: RoseSettings,
        conversation: List<ChatMessage>,
        known: List<String>,
        sessionId: String,
    ): List<String> {
        val dialogue = conversation.takeLast(14).joinToString("\n") { message ->
            val who = if (message.role == "user") "Человек" else "Rose"
            "$who: ${message.content.replace(Regex("\\s+"), " ").take(300)}"
        }.take(3200)
        if (dialogue.isBlank()) return emptyList()

        val prompt = buildString {
            appendLine("Ты ведёшь личную память Rose о хозяине. Ниже кусок переписки.")
            appendLine("Вытащи не больше трёх устойчивых фактов о человеке, которые пригодятся позже.")
            appendLine("Можно: имя, город, семья, работа и проекты, привычки, вкусы, планы.")
            appendLine("Нельзя: пароли, пин-коды, токены, ключи, номера карт, коды из смс,")
            appendLine("разовые цифры и суммы, сиюминутное настроение, догадки и домыслы.")
            appendLine("Каждый факт — короткая фраза от третьего лица, до 120 символов.")
            if (known.isNotEmpty()) {
                appendLine("Уже известно, не повторяй:")
                known.take(40).forEach { appendLine("- ${it.take(160)}") }
            }
            appendLine("Верни ровно JSON без markdown: {\"facts\":[\"...\"]}.")
            appendLine("Если запоминать нечего, верни {\"facts\":[]}.")
            appendLine("Переписка:")
            appendLine(dialogue)
        }
        val raw = try {
            client.complete(
                settings = settings.copy(personality = MEMORY_PERSONALITY),
                history = listOf(ChatMessage(role = "user", content = prompt)),
                sessionId = sessionId,
                capabilities = null,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return emptyList()
        }
        return filter(parse(raw), known).take(MAX_FACTS)
    }

    /** Разбор ответа модели: строки из JSON-массива, даже если вокруг есть текст. */
    fun parse(raw: String): List<String> {
        val start = raw.indexOf('[')
        val end = raw.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        val body = raw.substring(start + 1, end)
        return QUOTED.findAll(body)
            .map { unescape(it.groupValues[1]) }
            .filter { it.isNotBlank() }
            .toList()
    }

    /** Чистка: секреты и длинные цифры не берём, повторы известного схлопываем. */
    fun filter(facts: List<String>, known: List<String>): List<String> {
        val knownCanon = known.map { canon(it) }
        val result = ArrayList<String>()
        for (raw in facts) {
            val fact = clean(raw) ?: continue
            val current = canon(fact)
            if (knownCanon.any { same(it, current) }) continue
            if (result.any { same(canon(it), current) }) continue
            result += fact
            if (result.size >= MAX_FACTS) break
        }
        return result
    }

    private fun clean(raw: String): String? {
        val fact = raw.replace(Regex("\\s+"), " ")
            .trim()
            .trim('-', '•', '*', '"', '«', '»', '.', ' ')
            .take(160)
        if (fact.length < 3) return null
        val lower = fact.lowercase(Locale.ROOT)
        if (BANNED.any { lower.contains(it) }) return null
        if (LONG_DIGITS.containsMatchIn(fact)) return null
        return fact
    }

    private fun unescape(text: String): String = text
        .replace("\\\"", "\"")
        .replace("\\n", " ")
        .replace("\\t", " ")
        .replace("\\\\", "\\")

    private fun canon(text: String): String =
        text.lowercase(Locale.ROOT)
            .replace(Regex("[^а-яa-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun same(a: String, b: String): Boolean {
        if (a == b) return true
        val shortest = minOf(a.length, b.length)
        return shortest >= 10 && (a.contains(b) || b.contains(a))
    }

    private companion object {
        const val MAX_FACTS = 3

        val LONG_DIGITS = Regex("\\d{6,}")

        val QUOTED = Regex("\"((?:\\\\.|[^\"\\\\])*)\"")

        val BANNED = listOf(
            "пароль", "пин-код", "пинкод", "пин код", "токен", "ключ",
            "cvv", "cvc", "код из смс", "смс-код", "код подтверждения",
            "секретный код", "паспорт",
        )

        const val MEMORY_PERSONALITY =
            "Ты аккуратный архивариус личной памяти. Отвечаешь только JSON, без пояснений."
    }
}
