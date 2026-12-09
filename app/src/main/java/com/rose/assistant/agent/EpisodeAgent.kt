package com.rose.assistant.agent

import com.rose.assistant.api.ChatClient
import com.rose.assistant.api.ChatMessage
import com.rose.assistant.data.ChatRow
import com.rose.assistant.data.RoseSettings
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * Дневник Rose: раз в день сжимает переписку в короткий итог. Это не пересказ
 * всего чата, а 2-4 факта, которые нужны, чтобы вспомнить «вчера обсуждали».
 */
class EpisodeAgent(private val client: ChatClient = ChatClient()) {

    suspend fun summarize(
        settings: RoseSettings,
        day: String,
        messages: List<ChatRow>,
        sessionId: String,
    ): String? {
        if (messages.size < 2) return EpisodeBuilder.fallback(messages)
        val fallback = EpisodeBuilder.fallback(messages)
        if (!settings.isConfigured) return fallback
        val raw = try {
            client.complete(
                settings = settings.copy(personality = PERSONALITY),
                history = listOf(
                    ChatMessage(role = "user", content = EpisodeBuilder.prompt(day, messages)),
                ),
                sessionId = sessionId,
                capabilities = null,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return fallback
        }
        return EpisodeBuilder.parse(raw) ?: fallback
    }

    private companion object {
        const val PERSONALITY =
            "Ты аккуратный архивариус дневника. Отвечаешь только JSON, без пояснений."
    }
}

/** Чистая часть дневника: группировка, промпт, разбор и запасной итог. */
object EpisodeBuilder {

    private const val MAX_SUMMARY = 500
    private const val MAX_DIALOGUE = 3600

    fun group(
        rows: List<ChatRow>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        days: Int = 7,
    ): Map<String, List<ChatRow>> {
        val from = today.minusDays(days.toLong())
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()
        val to = today.atStartOfDay(zone).toInstant().toEpochMilli()
        return rows.asSequence()
            .filter { it.kind == null && it.text.isNotBlank() }
            .filter { it.createdAt in from until to }
            .groupBy {
                Instant.ofEpochMilli(it.createdAt)
                    .atZone(zone)
                    .toLocalDate()
                    .toString()
            }
            .toSortedMap()
    }

    fun prompt(day: String, messages: List<ChatRow>): String = buildString {
        appendLine("Ты ведёшь личный дневник Rose о хозяине. Ниже переписка за $day.")
        appendLine("Сожми в 2-4 короткие фразы от третьего лица: что обсуждали, что решили,")
        appendLine("что человек просил сделать или запомнить.")
        appendLine("Только факты из переписки. Без догадок, оценок и настроения.")
        appendLine("Не пиши пароли, коды, токены, номера карт и точные суммы.")
        appendLine("Если запоминать нечего, верни пустой summary.")
        appendLine("Верни ровно JSON без markdown: {\"summary\":\"...\"}.")
        appendLine("Переписка:")
        append(dialogue(messages))
    }

    fun dialogue(messages: List<ChatRow>): String = messages.joinToString("\n") { row ->
        val who = if (row.fromUser) "Человек" else "Rose"
        "$who: ${row.text.replace(Regex("\\s+"), " ").trim().take(320)}"
    }.take(MAX_DIALOGUE)

    fun parse(raw: String): String? {
        val match = SUMMARY.find(raw)
        val summary = match?.groupValues?.getOrNull(1)?.let(::unescape)
        return clean(summary ?: raw)
    }

    fun fallback(messages: List<ChatRow>): String? {
        val user = messages.filter { it.fromUser }
            .map { it.text.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotBlank() }
            .takeLast(6)
        val base = if (user.isNotEmpty()) {
            "Обсуждали: " + user.joinToString("; ")
        } else {
            messages.takeLast(3).joinToString("; ") {
                it.text.replace(Regex("\\s+"), " ").trim()
            }
        }
        return clean(base)?.take(320)
    }

    fun clean(raw: String): String? {
        val text = raw.replace(Regex("\\s+"), " ")
            .trim()
            .trim('"', '«', '»', '-', '•', '*', '`', ' ')
            .take(MAX_SUMMARY)
        if (text.length < 3) return null
        val lower = text.lowercase(Locale.ROOT)
        if (BANNED.any { lower.contains(it) }) return null
        if (lower == "нет" || lower == "ничего" || lower == "нечего") return null
        return text
    }

    private fun unescape(text: String): String = text
        .replace("\\\"", "\"")
        .replace("\\n", " ")
        .replace("\\t", " ")
        .replace("\\\\", "\\")

    private val SUMMARY = Regex("\"summary\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")

    private val BANNED = listOf(
        "пароль", "пин-код", "пинкод", "пин код", "токен", "ключ доступа",
        "cvv", "cvc", "код из смс", "смс-код", "код подтверждения",
        "номер карты", "паспорт",
    )
}
