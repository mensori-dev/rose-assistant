package com.rose.assistant.api

import com.rose.assistant.CrashLog
import com.rose.assistant.data.RECOMMENDED_MODELS
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.modelOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class ChatMessage(
    val role: String,
    val content: String,
    /** JPEG в base64 без заголовка data:, до MAX_ATTACHMENTS штук. */
    val images: List<String> = emptyList(),
)

open class ChatException(message: String) : Exception(message)

/** Сервер не умеет читать картинку: это лечится сменой модели, а не повтором. */
private class BlindImageException(message: String) : ChatException(message)

/**
 * Клиент для любого OpenAI-совместимого эндпоинта:
 * POST {url}/chat/completions с ключом в Authorization.
 *
 * Фото: если основная модель слепая (или сервер так ответил), запрос сам
 * уходит зрячей модели. В OpenCode это бесплатно и незаметно, на чужих
 * эндпоинтах подмена не делается, чтобы не ловить 404 на чужом названии.
 */
class ChatClient {

    suspend fun complete(
        settings: RoseSettings,
        history: List<ChatMessage>,
        sessionId: String? = null,
        /** null: не добавлять блок про глаза и руки (агенту кода он мешает). */
        capabilities: String? = com.rose.assistant.data.ROSE_CAPABILITIES,
        /** Зрячая модель на случай, если основная не читает фото. */
        visionFallback: String? = null,
        /** Позвали, когда за картинку отвечает уже другая модель. */
        onModelSwitched: ((String) -> Unit)? = null,
        /** Короткие служебные фразы не должны стоить как полный ответ. */
        maxTokens: Int = 1000,
        timeoutMs: Int = 90_000,
        /** Живые фразы о действиях говорятся свободнее обычного ответа. */
        temperature: Double = 0.8,
    ): String = withContext(Dispatchers.IO) {
        // Один и тот же срез истории: и для проверки картинок, и для запроса.
        val recent = history.takeLast(24)
        val hasImages = recent.any { it.images.isNotEmpty() }

        var model = settings.model
        var switched = false
        val fallback = if (hasImages) fallbackFor(settings, model, visionFallback) else null

        if (hasImages) {
            val images = recent.sumOf { it.images.size }
            // Диагностика: по логу видно, какая модель получила фото.
            CrashLog.write("vision", "фото $images шт → $model @ ${hostOf(settings.apiUrl)}")
        }

        // Модель уже известна как слепая: фото в неё не гоняем, сразу берём зрячую.
        if (hasImages && isBlind(model)) {
            if (fallback == null) throw BlindImageException(blindMessage(model))
            model = fallback
            switched = true
            onModelSwitched?.invoke(model)
        }

        try {
            request(
                settings = settings.copy(model = model),
                recent = recent,
                sessionId = sessionId,
                capabilities = capabilities,
                maxTokens = maxTokens,
                timeoutMs = timeoutMs,
                temperature = temperature,
            )
        } catch (e: BlindImageException) {
            if (switched || fallback == null) throw e
            // Сервер отказал впервые: запоминаем и переспрашиваем зрячую модель.
            runtimeBlind.add(model)
            CrashLog.write("vision", "модель $model отвергла картинку, смотрю через $fallback")
            onModelSwitched?.invoke(fallback)
            request(
                settings = settings.copy(model = fallback),
                recent = recent,
                sessionId = sessionId,
                capabilities = capabilities,
                maxTokens = maxTokens,
                timeoutMs = timeoutMs,
                temperature = temperature,
            )
        }
    }

    private fun request(
        settings: RoseSettings,
        recent: List<ChatMessage>,
        sessionId: String?,
        capabilities: String?,
        maxTokens: Int = 1000,
        timeoutMs: Int = 90_000,
        temperature: Double = 0.8,
    ): String {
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
            put("temperature", temperature)
            put("max_tokens", maxTokens)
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
                            // Знания о хозяине нужны только в разговоре:
                            // агенту кода и сборщику памяти они мешают.
                            val knowledge = settings.knowledge.trim()
                            if (knowledge.isNotEmpty()) {
                                append("\n\n")
                                append(knowledge)
                            }
                        }
                    }
                    put(JSONObject().put("role", "system").put("content", systemText))
                    recent.forEach { message ->
                        val content = if (message.images.isNotEmpty()) {
                            JSONArray().apply {
                                put(
                                    JSONObject()
                                        .put("type", "text")
                                        .put(
                                            "text",
                                            message.content.ifBlank {
                                                if (message.images.size == 1) {
                                                    "Что на этом фото?"
                                                } else {
                                                    "Что на этих фото?"
                                                }
                                            },
                                        ),
                                )
                                message.images.forEach { image ->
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
            connectTimeout = 10_000
            readTimeout = timeoutMs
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
                if (isImageRejection(text)) throw imageRejection(settings.model)
                val message = when {
                    code == 401 || code == 403 ->
                        "Ключ не подошёл ($code). Проверь его в настройках."

                    code == 404 ->
                        "Адрес или модель не найдены (404). Проверь URL и название модели."

                    code == 429 ->
                        "Слишком много запросов (429). Подожди немного и повтори."

                    code in 500..599 ->
                        "Сервер ответил ошибкой $code. Попробуй ещё раз."

                    else -> "Ошибка $code: $snippet"
                }
                throw ChatException(message)
            }

            val root = try {
                JSONObject(text)
            } catch (e: JSONException) {
                // Прокси бывает отвечает 200 и кладёт ошибку простым текстом,
                // например "ERROR: Cannot read image". Раньше это уезжало
                // в Piper и Rose читала английскую ошибку вслух.
                if (isImageRejection(text)) {
                    throw imageRejection(settings.model)
                }
                throw ChatException("Сервер вернул ответ, который я не смогла разобрать.")
            }
            root.optJSONObject("error")?.let { error ->
                val message = error.optString("message").ifBlank { text.take(300) }
                if (isImageRejection(message)) {
                    throw imageRejection(settings.model)
                }
                throw ChatException("Сервер вернул ошибку: ${message.take(200)}")
            }
            val reply = try {
                val choices = root.getJSONArray("choices")
                if (choices.length() == 0) throw ChatException(emptyReply(settings.model))
                choices.getJSONObject(0)
                    .getJSONObject("message")
                    .optString("content")
                    .trim()
            } catch (e: ChatException) {
                throw e
            } catch (e: JSONException) {
                throw ChatException("Сервер вернул ответ, который я не смогла разобрать.")
            }
            if (reply.isBlank()) throw ChatException(emptyReply(settings.model))
            // Английскую ошибку про картинку не показываем и не читаем вслух,
            // даже если сервер положил её в обычный ответ.
            if (isImageRejection(reply)) {
                throw imageRejection(settings.model)
            }
            return reply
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

    /**
     * Кого просить посмотреть фото: сначала явный выбор в настройках,
     * потом (только на подписке OpenCode) первая зрячая модель списка.
     */
    private fun fallbackFor(
        settings: RoseSettings,
        model: String,
        explicit: String?,
    ): String? {
        val chosen = explicit?.trim().orEmpty()
        if (chosen.isNotEmpty() && !chosen.equals(model, true)) return chosen
        val fromSettings = settings.visionModel.trim()
        if (fromSettings.isNotEmpty() && !fromSettings.equals(model, true)) return fromSettings
        // На чужом эндпоинте названия моделей свои: там подмену не угадываем.
        if (!settings.apiUrl.contains("opencode.ai", ignoreCase = true)) return null
        return RECOMMENDED_MODELS.firstOrNull { it.vision && !it.id.equals(model, true) }?.id
    }

    /** Хост без схемы: в логе достаточно «opencode.ai», без лишнего шума. */
    private fun hostOf(endpoint: String): String =
        runCatching { URL(endpoint.trim()).host }.getOrNull().orEmpty()

    /** Прокси сообщает «картинку не читаю» по-разному: ловим все знакомые фразы. */
    private fun isImageRejection(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        return IMAGE_REJECTIONS.any { lower.contains(it) }
    }

    /** Сервер отказал в картинке: запоминаем модель как слепую до перезапуска. */
    private fun imageRejection(model: String): BlindImageException {
        runtimeBlind.add(model)
        CrashLog.write("vision", "модель $model отвергла картинку, помечена слепой")
        return BlindImageException(blindMessage(model))
    }

    private fun isBlind(model: String): Boolean =
        modelOption(model)?.blind == true || runtimeBlind.contains(model)

    private fun blindMessage(model: String): String =
        "Модель $model не видит картинки, а запасной зрячей нет. " +
            "Выбери модель для зрения в настройках, раздел «Живой режим»."

    private fun emptyReply(model: String): String =
        "Модель $model вернула пустой ответ."

    private companion object {
        /** Модели, которые сервер уже назвал слепыми в этом запуске. */
        private val runtimeBlind: MutableSet<String> =
            java.util.Collections.synchronizedSet(mutableSetOf<String>())

        val IMAGE_REJECTIONS = listOf(
            "cannot read image",
            "can not read image",
            "can't read image",
            "unable to read image",
            "does not support image",
            "doesn't support image",
            "do not support image",
            "image input is not supported",
            "image input not supported",
            "images are not supported",
            "unsupported image",
            "not support vision",
            "does not support vision",
        )
    }
}
