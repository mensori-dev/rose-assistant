package com.rose.assistant.agent

import com.rose.assistant.api.ChatClient
import com.rose.assistant.api.ChatMessage
import com.rose.assistant.data.RoseSettings
import kotlinx.coroutines.CancellationException
import java.util.Locale

/**
 * Что человек попросил сделать. Роутер только предлагает намерение, а права на
 * исполнение остаются у RoseViewModel: опасное спрашивает подтверждение через
 * askConfirm, банки режет DangerousActions, а код и сборка роутеру недоступны.
 */
data class RoseIntent(
    val action: String,
    val app: String = "",
    val text: String = "",
    val count: Int = 1,
    val up: Boolean = false,
) {
    val isAction: Boolean get() = action != IntentRouter.CHAT
}

/**
 * Живая фраза вроде «напиши маме в ватсапе что опаздываю» → короткое действие.
 * Модель отвечает одним JSON; любой сбой или «chat» возвращает нас в обычный
 * разговор. Это нарочно: роутер не должен мешать болтать и не должен блокировать.
 */
class IntentRouter(private val client: ChatClient) {

    suspend fun decide(settings: RoseSettings, phrase: String): RoseIntent? {
        val raw = try {
            client.complete(
                settings = settings.copy(personality = PROMPT),
                history = listOf(ChatMessage(role = "user", content = phrase)),
                // Роутер не продолжает беседу и не копит историю.
                sessionId = null,
                capabilities = null,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Сеть, ключ, пустой ответ — всё это повод просто ответить текстом.
            return null
        }
        return parse(raw)?.takeIf { it.isAction }
    }

    companion object {
        const val CHAT = "chat"
        const val OPEN = "open"
        const val READ = "read"
        const val NOTIFICATIONS = "notifications"
        const val TAP = "tap"
        const val TYPE = "type"
        const val SEND = "send"
        const val SCROLL = "scroll"
        const val AGENT = "agent"

        /**
         * Слова-просьбы. Достаточно основы: «открой», «откройте», «напиши»,
         * «напишите» ловятся одним куском.
         */
        private val IMPERATIVES = listOf(
            "открой", "откры", "закрой", "запуст", "зайд", "перейд", "вруб", "выруб",
            "включи", "выключ", "напиш", "напис", "напечат", "введ", "набер", "нажм", "тапн",
            "тыкн", "отправ", "скин", "перешл", "ответь", "позвон", "покаж", "посмотр",
            "гляд", "глян", "прочит", "прочита", "провер", "найд", "пролист", "листн",
            "прокрут", "скролл", "свайп", "вернис", "скача", "установ", "обнов",
            "удал", "созда", "добав", "закаж", "куп", "оплат", "перевед", "подпиш",
            "лайкн", "сохран", "постав", "поменяй", "измени", "пришл", "шепни",
        )

        /** С этих слов начинается вопрос, а не задача: «как открыть тикток». */
        private val QUESTION_START = setOf(
            "как", "почему", "зачем", "когда", "где", "куда", "откуда", "кто",
            "сколько", "какой", "какая", "какое", "какие", "чей", "чьи",
        )

        /** Похоже ли сообщение на просьбу, а не на разговор. Без модели. */
        fun looksLikeAction(phrase: String): Boolean {
            val text = phrase.lowercase(Locale.ROOT).replace('ё', 'е')
                .replaceFirst(Regex("^\\s*роуз[,\\s!.]*"), "")
                .trim()
            if (text.length < 3) return false
            val words = text.split(' ', '\n', '\t').filter { it.isNotBlank() }
            if (words.isEmpty()) return false
            val first = words.first().trim(',', '.', '!', '?', ':', ';')
            if (first in QUESTION_START) return false
            // «Пожалуйста, открой…» и «можешь открыть…» пускаем, глагол в начале.
            return words.any { word ->
                val clean = word.trim(',', '.', '!', '?', ':', ';', '«', '»', '"')
                IMPERATIVES.any { clean.startsWith(it) }
            }
        }

        /** Разбор ответа модели. null значит «не разобрали», CHAT — «это разговор». */
        fun parse(raw: String): RoseIntent? {
            val json = extractJson(raw) ?: return null
            val rawAction = field(json, "action") ?: return null
            val action = normalizeAction(rawAction)
            val app = clean(field(json, "app"))
            val text = clean(field(json, "text"))
            val count = field(json, "count").orEmpty().toIntOrNull() ?: 1
            val up = field(json, "up").orEmpty().trim().equals("true", ignoreCase = true) ||
                text.lowercase(Locale.ROOT) == "вверх"
            return RoseIntent(
                action = action,
                app = app,
                text = text,
                count = count.coerceIn(1, 50),
                up = up,
            )
        }

        private fun normalizeAction(raw: String): String {
            val value = raw.trim().lowercase(Locale.ROOT).trim('"', '\'', '.', ',')
            return when (value) {
                OPEN, "открыть", "launch", "open_app", "app" -> OPEN
                READ, "прочитать", "read_app", "look" -> READ
                NOTIFICATIONS, "уведомления", "notification", "notify" -> NOTIFICATIONS
                TAP, "нажать", "click", "press" -> TAP
                TYPE, "ввести", "напечатать", "write", "input" -> TYPE
                SEND, "отправить", "submit" -> SEND
                SCROLL, "листать", "swipe", "scroll_down" -> SCROLL
                AGENT, "агент", "task", "do" -> AGENT
                CHAT, "разговор", "talk", "answer", "none", "" -> CHAT
                // Незнакомое действие не исполняем: это просто разговор.
                else -> CHAT
            }
        }

        /** Берём первый {...} — так переживаем markdown-обёртки и болтовню вокруг. */
        private fun extractJson(raw: String): String? {
            val start = raw.indexOf('{')
            if (start < 0) return null
            val end = raw.lastIndexOf('}')
            if (end <= start) return null
            return raw.substring(start, end + 1)
        }

        /**
         * Плоское поле JSON без org.json: в юнит-тестах Android-заглушки бросают
         * исключение, а роутер должен быть проверяемым без телефона.
         */
        private fun field(json: String, key: String): String? {
            val regex = Regex(
                "\"?" + Regex.escape(key) + "\"?\\s*:\\s*(?:\"((?:[^\"\\\\]|\\\\.)*)\"|([-\\w.]+))",
                RegexOption.IGNORE_CASE,
            )
            val match = regex.find(json) ?: return null
            val quoted = match.groups[1]?.value
            return if (quoted != null) unescape(quoted) else match.groups[2]?.value
        }

        private fun unescape(value: String): String =
            value.replace("\\n", "\n")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .trim()

        private fun clean(value: String?): String =
            value.orEmpty().trim().trim('"', '«', '»').trim()

        private val PROMPT = """
            Ты разбираешь просьбу человека в одно короткое действие. Отвечай одним
            JSON-объектом и больше ничем. Поля: action, app, text, count, up.

            Действия:
            "open" — открыть приложение; app.
            "read" — прочитать экран или сообщения; app (пусто — текущий экран).
            "notifications" — уведомления; app.
            "tap" — нажать по тексту; text.
            "type" — напечатать текст; text.
            "send" — отправить уже набранное сообщение.
            "scroll" — листать; count и up.
            "agent" — сложная задача по телефону: найти чат, написать и отправить,
              оформить заказ, пройти по шагам; text — задача целиком.
            "chat" — это разговор, а не просьба.

            Примеры:
            «напиши маме в ватсапе что опаздываю» → agent, text «напиши маме в ватсапе что опаздываю»
            «что мне написали в телеге» → read, app «телеграм»
            «открой ютуб» → open, app «ютуб»
            «нажми лайк» → tap, text «лайк»
            «сколько лидов», «как дела», «что думаешь» → chat

            Правила:
            - app пиши простым именем: ватсап, телеграм, вк, тикток, ютуб, камера.
            - count для листания: число, по умолчанию 1.
            - Если человек просто разговаривает или спрашивает мнение — chat.
            - Ничего не выдумывай: только то действие, о котором попросили.
        """.trimIndent()
    }
}
