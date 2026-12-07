package com.rose.assistant.api

import com.rose.assistant.data.RoseSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class ChatMessage(
    val role: String,
    val content: String,
    /** JPEG в base64 без заголовка data:, только для последнего фото. */
    val imageBase64: String? = null,
)

class ChatException(message: String) : Exception(message)

/**
 * Клиент для любого OpenAI-совместимого эндпоинта:
 * POST {url}/chat/completions с ключом в Authorization.
 */
class ChatClient {

    suspend fun complete(
        settings: RoseSettings,
        history: List<ChatMessage>,
        sessionId: String? = null,
        /** null: не добавлять блок про глаза и руки (агенту кода он мешает). */
        capabilities: String? = com.rose.assistant.data.ROSE_CAPABILITIES,
    ): String =
        withContext(Dispatchers.IO) {
            val rawUrl = settings.apiUrl.trim().trimEnd('/')
            if (!rawUrl.startsWith("https://")) {
                throw ChatException(
                    if (rawUrl.startsWith("http://")) {
                        "Нужен адрес https://: обычный http Android блокирует."
                    } else {
                        "Адрес API должен начинаться с https://."
                    },
                )
            }
            val endpoint = if (rawUrl.endsWith("/chat/completions")) rawUrl else "$rawUrl/chat/completions"

            val body = JSONObject().apply {
                put("model", settings.model)
                put("temperature", 0.8)
                put("max_tokens", 1000)
                // GLM на z.ai по умолчанию "думает" перед ответом: для голосового
                // ассистента это лишние секунды и токены, поэтому глушим.
                if (endpoint.contains("z.ai")) {
                    put("thinking", JSONObject().put("type", "disabled"))
                }
                put(
                    "messages",
                    JSONArray().apply {
                        // Возможности клеим к характеру в одно системное сообщение:
                        // отдельным блоком модель его чаще игнорирует.
                        val systemText = buildString {
                            append(settings.personality)
                            if (capabilities != null) {
                                if (isNotEmpty()) append("\n\n")
                                append(capabilities)
                            }
                        }
                        put(JSONObject().put("role", "system").put("content", systemText))
                        history.takeLast(24).forEach { message ->
                            val image = message.imageBase64
                            val content = if (image != null) {
                                JSONArray().apply {
                                    put(
                                        JSONObject()
                                            .put("type", "text")
                                            .put(
                                                "text",
                                                message.content.ifBlank { "Что на этом фото?" },
                                            ),
                                    )
                                    put(
                                        JSONObject()
                                            .put("type", "image_url")
                                            .put(
                                                "image_url",
                                                JSONObject().put(
                                                    "url",
                                                    "data:image/jpeg;base64,$image",
                                                ),
                                            ),
                                    )
                                }
                            } else {
                                message.content
                            }
                            put(JSONObject().put("role", message.role).put("content", content))
                        }
                    },
                )
            }

            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 90_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer ${settings.apiKey.trim()}")
                setRequestProperty("X-Title", "Rose")
                setRequestProperty("User-Agent", "Rose/0.5 (personal assistant)")
                if (rawUrl.contains("opencode.ai") && !sessionId.isNullOrBlank()) {
                    setRequestProperty("x-opencode-session", sessionId)
                }
            }

            try {
                connection.outputStream.use { stream ->
                    stream.write(body.toString().toByteArray(Charsets.UTF_8))
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

                if (code !in 200..299) {
                    val snippet = text.take(300).ifBlank { "пустой ответ" }
                    val lower = text.lowercase()
                    throw ChatException(
                        when {
                            lower.contains("does not support image") ||
                                (lower.contains("image") && lower.contains("support")) ->
                                "Эта модель не видит картинки. Выбери в настройках модель с пометкой «видит фото»."

                            code == 401 || code == 403 ->
                                "Ключ не подошёл ($code). Проверь его в настройках."

                            code == 404 ->
                                "Адрес или модель не найдены (404). Проверь URL и название модели."

                            code == 429 ->
                                "Слишком много запросов (429). Подожди немного и повтори."

                            code in 500..599 ->
                                "Сервер ответил ошибкой $code. Попробуй ещё раз."

                            else -> "Ошибка $code: $snippet"
                        },
                    )
                }

                try {
                    val choices = JSONObject(text).getJSONArray("choices")
                    if (choices.length() == 0) throw ChatException("Модель вернула пустой ответ.")
                    val reply = choices.getJSONObject(0)
                        .getJSONObject("message")
                        .optString("content")
                        .trim()
                    if (reply.isBlank()) throw ChatException("Модель вернула пустой ответ.")
                    reply
                } catch (e: JSONException) {
                    throw ChatException("Сервер вернул ответ, который я не смогла разобрать.")
                }
            } catch (e: ChatException) {
                throw e
            } catch (e: java.net.SocketTimeoutException) {
                throw ChatException("Не дождалась ответа, связь медленная. Попробуй ещё раз.")
            } catch (e: IOException) {
                throw ChatException("Нет связи с сервером. Проверь интернет и адрес API.")
            } catch (e: IllegalArgumentException) {
                throw ChatException("Некорректный адрес API. Проверь его в настройках.")
            } finally {
                connection.disconnect()
            }
        }
}
