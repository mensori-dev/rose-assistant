package com.rose.assistant.agent

import android.content.Context
import com.rose.assistant.api.ChatClient
import com.rose.assistant.api.ChatException
import com.rose.assistant.api.ChatMessage
import com.rose.assistant.automation.DangerousActions
import com.rose.assistant.automation.InstalledApps
import com.rose.assistant.automation.RoseApp
import com.rose.assistant.automation.RoseEyes
import com.rose.assistant.data.RoseSettings
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.Locale

/**
 * Агент по телефону: смотрит на экран, выбирает одно действие, делает его и
 * смотрит снова. Так Rose выполняет задачи из нескольких шагов без человека.
 *
 * Модель не получает прав сама: она только просит действие JSON-объектом,
 * а приложение решает, можно ли его выполнять. Опасные кнопки (отправить,
 * оплатить, удалить) агент не нажимает и возвращает вопрос на подтверждение.
 */
class RoseAgent(
    private val context: Context,
    private val settings: RoseSettings,
    private val client: ChatClient,
    private val sessionId: String? = null,
    private val maxSteps: Int = 30,
) {

    data class Action(
        val action: String,
        val text: String = "",
        val app: String = "",
        val direction: String = "down",
        val count: Int = 1,
        val message: String = "",
    )

    suspend fun run(
        task: String,
        onProgress: (String) -> Unit,
        onStepDone: suspend (String) -> Unit = {},
        onCounter: (Int, Int) -> Unit = { _, _ -> },
    ): String {
        if (!settings.isConfigured) return "Сначала заполни настройки API."
        if (!RoseEyes.isEnabled(context)) return RoseEyes.NO_ACCESS

        val agentSettings = settings.copy(personality = PROMPT)
        val history = mutableListOf<ChatMessage>()
        history += ChatMessage(role = "user", content = "Задача: $task")
        var emptyWaits = 0
        var step = 0
        var lastAction = ""
        var lastScreen = ""
        var repeats = 0
        var stillScreen = 0
        var parseFails = 0
        var successes = 0
        var scrolled = 0

        while (maxSteps <= 0 || step < maxSteps) {
            if (step >= MAX_ABSOLUTE_STEPS) {
                return "Остановилась: слишком много шагов. Проверь экран."
            }
            val screen = RoseEyes.read()
            val lines = screen?.lines.orEmpty()
                .map { it.trim() }
                .filter { it.length >= 2 }
                .distinct()
                .take(80)
            if (lines.isEmpty()) {
                emptyWaits++
                if (emptyWaits > 3) {
                    return "Экран не читается: приложение не отдаёт текст. Проверь доступность."
                }
                onProgress("Жду, пока экран прогрузится…")
                delay(1400)
                continue
            }
            emptyWaits = 0
            val counter = if (maxSteps > 0) "шаг ${step + 1} из $maxSteps…" else "шаг ${step + 1}…"
            onCounter(step + 1, maxSteps)
            onProgress("Смотрю экран, $counter")
            val full = lines.joinToString("\n")
            val snapshot = if (full.length > 3000) {
                full.take(1200) + "\n…\n" + full.takeLast(1800)
            } else {
                full
            }
            val stepPrompt = ChatMessage(
                role = "user",
                content = "Экран (${screen?.packageName.orEmpty()}):\n$snapshot\n\n" +
                    "Верни ровно один JSON.",
            )
            val recent = if (history.size > 9) {
                listOf(history.first()) + history.drop(1).takeLast(8)
            } else {
                history
            }
            val reply = try {
                askModel(agentSettings, recent + stepPrompt)
            } catch (e: ChatException) {
                // Модель отказала на середине: не притворяемся, что всё вышло,
                // но и не теряем то, что уже сделано.
                return buildString {
                    append("Остановилась: ").append(e.message ?: "модель не ответила.")
                    if (successes > 0) {
                        append(" Успела сделать шагов: ").append(successes).append('.')
                    }
                }
            }
            history += ChatMessage(role = "assistant", content = reply)

            val action = parse(reply)
            if (action == null) {
                parseFails++
                if (parseFails >= 3) {
                    return "Модель не возвращает JSON. Остановилась, чтобы не жечь лимит."
                }
                history += ChatMessage(
                    role = "user",
                    content = "Это не JSON. Верни ровно один JSON-объект, без текста вокруг.",
                )
                step++
                continue
            }
            parseFails = 0

            val signature = action.action + "|" + action.text + "|" + action.app
            if (action.action != "wait" && snapshot == lastScreen) {
                stillScreen++
                if (stillScreen >= 5) {
                    return "Застряла: экран не меняется пять шагов подряд. Остановилась."
                }
            } else {
                stillScreen = 0
            }
            if (signature == lastAction && snapshot == lastScreen &&
                action.action != "wait"
            ) {
                repeats++
                if (repeats >= 2) {
                    return "Застряла: три раза подряд одно и то же, экран не меняется. Остановилась."
                }
            } else {
                repeats = 0
            }
            lastAction = signature
            lastScreen = snapshot

            when (action.action) {
                "done" -> {
                    if (successes == 0) {
                        return "Я не сделала ни одного действия. Проверь, что приложение " +
                            "открылось и доступность включена."
                    }
                    if (task.lowercase(Locale.ROOT).contains("пролист") && scrolled == 0) {
                        return "Я не смогла пролистать ни одного видео. Экран не менялся."
                    }
                    return action.message.ifBlank { "Готово." }
                }
                "ask" -> return action.message.ifBlank { "Нужно уточнение." }
                else -> {
                    onProgress(progressText(action))
                    val result = runCatching {
                        execute(action, screen?.packageName.orEmpty())
                    }.getOrElse { error ->
                        if (error is kotlinx.coroutines.CancellationException) throw error
                        "Ошибка: ${error.message ?: error.javaClass.simpleName}"
                    }
                    if (result.startsWith(DANGER_PREFIX)) {
                        return result.removePrefix(DANGER_PREFIX)
                    }
                    if (action.action != "wait") {
                        val success = !result.startsWith("Ошибка") &&
                            !result.startsWith("Экран не изменился") &&
                            !result.contains("не нашла") &&
                            !result.contains("не нажимается") &&
                            !result.contains("не открылся") &&
                            !result.contains("не указан")
                        if (success) successes++
                        if (action.action == "scroll" && success) scrolled++
                        onStepDone(progressText(action))
                    }
                    history += ChatMessage(role = "user", content = "Результат: $result")
                    delay(700)
                }
            }
            step++
        }
        return if (maxSteps > 0) {
            "Остановилась после $maxSteps шагов. Проверь экран: что успела, то сделала."
        } else {
            "Остановилась. Проверь экран: что успела, то сделала."
        }
    }

    /**
     * Запрос одного шага с повтором на временный сбой. Прокси иногда отдаёт
     * пустой ответ или обрывает связь, и раньше агент умирал с первого раза.
     * Постоянные ошибки (ключ, адрес, «не вижу картинку») не повторяем.
     */
    private suspend fun askModel(
        settings: RoseSettings,
        history: List<ChatMessage>,
    ): String {
        var lastError: ChatException? = null
        for (attempt in 1..MAX_ATTEMPTS) {
            try {
                return client.complete(
                    settings = settings,
                    history = history,
                    sessionId = sessionId,
                    capabilities = null,
                )
            } catch (e: ChatException) {
                lastError = e
                if (!isTransient(e.message) || attempt == MAX_ATTEMPTS) break
                delay(800L * attempt)
            }
        }
        throw lastError ?: ChatException("Модель не ответила.")
    }

    /** Сбой, который лечится повтором, а не настройками. */
    private fun isTransient(message: String?): Boolean {
        val text = message.orEmpty()
        return text.contains("пустой ответ") ||
            text.contains("Не дождалась ответа") ||
            text.contains("Нет связи") ||
            text.contains("ответил ошибкой") ||
            text.contains("Слишком много запросов")
    }

    private suspend fun execute(action: Action, packageName: String): String = when (action.action) {
        "tap" -> {
            val text = action.text.trim()
            val livePackage = RoseEyes.currentPackage().orEmpty()
            val blocked = DangerousActions.isDangerousPackage(packageName) ||
                DangerousActions.isDangerousPackage(livePackage) ||
                packageName.isBlank() || livePackage.isBlank()
            when {
                text.isBlank() -> "Не указан текст для нажатия."
                blocked ->
                    "$DANGER_PREFIX Это банк, платёжное приложение или неизвестный экран. " +
                        "Сама не нажимаю: сделай это сам."
                DangerousActions.isDangerous(text) ->
                    "$DANGER_PREFIX На экране «$text». Нажми сам или скажи " +
                        "«нажми $text», и я спрошу подтверждение."
                else -> RoseEyes.tap(text)
            }
        }

        "type" -> {
            val livePackage = RoseEyes.currentPackage().orEmpty()
            val blocked = DangerousActions.isDangerousPackage(packageName) ||
                DangerousActions.isDangerousPackage(livePackage) ||
                packageName.isBlank() || livePackage.isBlank()
            when {
                action.text.isBlank() -> "Не указан текст."
                blocked ->
                    "$DANGER_PREFIX В банке, платёжном приложении или неизвестном экране " +
                        "я не печатаю. Сделай сам."
                else -> RoseEyes.type(action.text)
            }
        }

        "scroll" -> {
            val before = RoseEyes.read()?.text()
            val down = action.direction.lowercase(Locale.ROOT) != "up"
            val count = action.count.coerceIn(1, 5)
            repeat(count) {
                RoseEyes.scroll(down)
                if (count > 1) delay(500)
            }
            val after = RoseEyes.read()?.text()
            if (before != null && after == before) {
                "Экран не изменился после свайпа."
            } else if (down) {
                "Листнула вниз ($count)."
            } else {
                "Листнула вверх ($count)."
            }
        }

        "back" -> RoseEyes.back()

        "open" -> {
            val query = action.text.ifBlank { action.app }.trim()
            if (query.isBlank()) return "Не указано приложение."
            val known = RoseApp.byAlias(query)
            if (known != null) {
                return if (RoseEyes.open(context, known)) {
                    "Открыла ${known.title}."
                } else {
                    "${known.title} не открылся."
                }
            }
            val found = InstalledApps.find(context, query)
                ?: return "Приложение «$query» не нашла."
            if (RoseEyes.openPackage(context, found.packageName)) {
                "Открыла ${found.label}."
            } else {
                "${found.label} не открылся."
            }
        }

        "url" -> {
            val url = action.text.ifBlank { action.app }.trim()
            when {
                url.isBlank() -> "Не указан адрес."
                !url.startsWith("http://") && !url.startsWith("https://") ->
                    "Не открываю «$url»: нужен адрес http или https."

                RoseEyes.openUrl(context, url) -> "Открыла $url."
                else -> "Не смогла открыть $url."
            }
        }

        "wait" -> {
            delay(1600)
            "Подождала."
        }

        else -> "Неизвестное действие «${action.action}». Доступны: tap, type, scroll, " +
            "back, open, url, wait, done, ask."
    }

    private fun parse(raw: String): Action? {
        val start = raw.indexOf('{')
        val end = raw.indexOf('}', start)
        if (start < 0 || end <= start) return null
        val json = runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull()
            ?: return null
        val action = str(json, "action").trim().lowercase(Locale.ROOT)
        if (action.isBlank()) return null
        val count = when (val rawCount = json.opt("count")) {
            is Number -> rawCount.toInt()
            is String -> rawCount.toIntOrNull() ?: 1
            else -> 1
        }
        return Action(
            action = action,
            text = str(json, "text"),
            app = str(json, "app"),
            direction = str(json, "direction").ifBlank { "down" },
            count = count,
            message = str(json, "answer")
                .ifBlank { str(json, "question") }
                .ifBlank { str(json, "message") },
        )
    }

    private fun str(json: JSONObject, key: String): String =
        if (json.isNull(key)) "" else json.optString(key).let { if (it == "null") "" else it }

    private fun progressText(action: Action): String = when (action.action) {
        "tap" -> "Нажимаю «${action.text}»…"
        "type" -> "Печатаю…"
        "scroll" -> "Листаю…"
        "back" -> "Назад…"
        "open" -> "Открываю ${action.text.ifBlank { action.app }}…"
        "url" -> "Открываю сайт…"
        "wait" -> "Жду…"
        else -> "Делаю ${action.action}…"
    }

    private companion object {
        const val DANGER_PREFIX = "СТОП: "
        const val MAX_ABSOLUTE_STEPS = 200

        /** Сколько раз пробуем один шаг, прежде чем честно сдаться. */
        const val MAX_ATTEMPTS = 3

        val PROMPT = """
            Ты Rose, исполнитель действий на Android-телефоне. У тебя есть служба
            доступности: можно нажимать, печатать, листать, открывать приложения.
            Человек не видит твоих мыслей, поэтому не пиши пояснений. На каждый шаг
            верни РОВНО один JSON-объект без markdown и без текста вокруг.

            Действия:
            {"action":"tap","text":"текст на экране"} — нажать элемент, в тексте которого есть эта строка
            {"action":"type","text":"..."} — напечатать в поле ввода
            {"action":"scroll","direction":"down","count":1} — листнуть
            {"action":"back"} — вернуться назад
            {"action":"open","app":"название приложения"} — открыть приложение
            {"action":"url","text":"https://kwork.ru/messages"} — открыть сайт в браузере
            {"action":"wait"} — подождать загрузки
            {"action":"done","answer":"что сделано"} — задача выполнена
            {"action":"ask","question":"что уточнить"} — без человека не справиться

            Правила:
            - Один шаг за раз, не придумывай несколько действий.
            - Не нажимай «Отправить», «Оплатить», «Купить», «Удалить», «Позвонить»:
              верни ask и попроси подтверждения.
            - Если нужного текста нет, верни wait или scroll, не выдумывай кнопки.
            - Опирайся только на текст экрана.
        """.trimIndent()
    }
}
