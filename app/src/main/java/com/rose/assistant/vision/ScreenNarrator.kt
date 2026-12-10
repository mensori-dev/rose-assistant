package com.rose.assistant.vision

import android.content.Context
import android.util.Base64
import com.rose.assistant.api.ChatClient
import com.rose.assistant.api.ChatMessage
import com.rose.assistant.automation.RoseEyes
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.modelOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Живые глаза: смотрит на экран и возвращает одну короткую фразу для озвучки.
 * Сначала пробует картинку (720 px) и текст доступности, потом только текст.
 */
class ScreenNarrator(
    private val context: Context,
    private val settings: RoseSettings,
    private val client: ChatClient,
    private val sessionId: String? = null,
) {

    suspend fun look(action: String): String {
        if (!settings.isConfigured) return action
        val screen = RoseEyes.read()
        val text = screen?.lines.orEmpty()
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()
            .take(40)
            .joinToString("\n")
            .take(1200)

        val model = settings.visionModel.ifBlank { settings.model }
        val visionSettings = settings.copy(model = model)
        val prompt = buildString {
            append("Ты смотришь на экран Android. Действие: ").append(action).append(". ")
            append("Одной короткой фразой по-русски, максимум 12 слов: что видно и лёгкий комментарий. ")
            append("Только по экрану, ничего не выдумывай.")
            if (text.isNotBlank()) append("\n\nТекст экрана:\n").append(text)
        }

        val shot = if (modelOption(model)?.blind == true) {
            // Слепой модели снимок не поможет: сразу идём по тексту экрана.
            null
        } else {
            runCatching { RoseEyes.screenshot(context, 720) }.getOrNull()
        }
        val base64 = shot?.let { file ->
            withContext(Dispatchers.IO) {
                runCatching {
                    Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                }.getOrNull()
            }
        }
        if (base64 != null) {
            val reply = try {
                client.complete(
                    settings = visionSettings,
                    history = listOf(
                        ChatMessage(
                            role = "user",
                            content = prompt,
                            images = listOfNotNull(base64),
                        ),
                    ),
                    sessionId = sessionId,
                    capabilities = null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (!reply.isNullOrBlank()) {
                val cleaned = clean(reply)
                if (cleaned.isNotBlank()) return cleaned
            }
        }

        if (text.isNotBlank()) {
            val textPrompt = "Экран Android. $action. Одной короткой фразой по-русски, " +
                "максимум 12 слов: что видно и лёгкий комментарий. Только по тексту.\n\n$text"
            val reply = try {
                client.complete(
                    settings = visionSettings,
                    history = listOf(ChatMessage(role = "user", content = textPrompt)),
                    sessionId = sessionId,
                    capabilities = null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (!reply.isNullOrBlank()) {
                val cleaned = clean(reply)
                if (cleaned.isNotBlank()) return cleaned
            }
        }
        return fallback(action, text)
    }

    private fun clean(raw: String): String {
        val line = raw
            .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
            .replace(Regex("[`*#]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('"', '«', '»', '.', ' ')
        return if (line.length > 180) line.take(180).substringBeforeLast(' ') else line
    }

    private fun fallback(action: String, text: String): String {
        if (text.isBlank()) return action
        val short = text.lineSequence().firstOrNull().orEmpty().take(80)
        return if (short.isBlank()) action else "$action. Вижу: $short."
    }
}
