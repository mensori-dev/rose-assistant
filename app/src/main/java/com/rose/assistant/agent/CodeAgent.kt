package com.rose.assistant.agent

import android.content.Context
import com.rose.assistant.api.ChatClient
import com.rose.assistant.api.ChatMessage
import com.rose.assistant.api.GitHubClient
import com.rose.assistant.api.GitHubException
import com.rose.assistant.automation.ApkInstaller
import com.rose.assistant.data.RoseSettings
import org.json.JSONObject
import java.io.File

/**
 * Агент по коду: модель получает задачу и на каждом шаге возвращает один
 * JSON-инструмент, приложение его выполняет и отдаёт результат обратно.
 * Так Rose правит файлы в GitHub и запускает сборку APK прямо с телефона.
 */
class CodeAgent(
    private val context: Context,
    private val settings: RoseSettings,
    private val client: ChatClient,
    private val github: GitHubClient,
    private val sessionId: String,
) {

    data class Action(
        val tool: String,
        val path: String = "",
        val content: String = "",
        val message: String = "",
    )

    suspend fun run(
        task: String,
        onProgress: (String) -> Unit,
        onCounter: (Int, Int) -> Unit = { _, _ -> },
    ): String {
        val agentSettings = settings.copy(personality = prompt(settings))
        val history = mutableListOf<ChatMessage>()
        history += ChatMessage(role = "user", content = "Задача: $task")

        repeat(MAX_STEPS) { index ->
            onCounter(index + 1, MAX_STEPS)
            onProgress("Думаю, шаг ${index + 1} из $MAX_STEPS…")
            val reply = client.complete(
                settings = agentSettings,
                history = history,
                sessionId = sessionId,
                capabilities = null,
            )
            val action = parse(reply)
                ?: return "Не разобрала шаг модели: ${reply.take(300)}"
            history += ChatMessage(role = "assistant", content = reply)

            if (action.tool == "finish") {
                return action.message.ifBlank { "Готово." }
            }

            onProgress(progressText(action))
            val result = runCatching { execute(action) }.getOrElse { error ->
                "Ошибка: ${error.message ?: error.javaClass.simpleName}"
            }
            history += ChatMessage(
                role = "user",
                content = "Результат шага: ${result.take(5000)}",
            )
        }
        return "Остановилась после $MAX_STEPS шагов. Проверь, что успела, в GitHub."
    }

    private suspend fun execute(action: Action): String = when (action.tool) {
        "list_files" -> {
            val path = action.path.trim().trim('/').ifBlank { "" }
            val entries = github.list(settings, path)
            if (entries.isEmpty()) {
                "Пусто или такой папки нет."
            } else {
                entries.take(80).joinToString("\n") { "${it.type}\t${it.path}" }
            }
        }

        "read_file" -> {
            if (action.path.isBlank()) return "Не указан путь."
            github.readFile(settings, action.path)
                ?: "Файла нет: ${action.path}"
        }

        "write_file" -> {
            if (action.path.isBlank()) return "Не указан путь."
            if (action.content.isBlank()) return "Пустое содержимое, писать нечего."
            val message = action.message.ifBlank { "Rose: обновлён ${action.path}" }
            val sha = github.writeFile(settings, action.path, action.content, message)
            "Записано: ${action.path}, коммит ${sha?.take(7) ?: "без sha"}."
        }

        "build" -> {
            github.dispatchBuild(settings, WORKFLOW)
            "Сборка запущена. Узнать результат: инструмент status."
        }

        "status" -> {
            val run = github.latestRun(settings)
                ?: return "Сборок ещё не было."
            val base = github.describeRun(run)
            if (run.status != "completed") return base
            val artifacts = runCatching { github.artifacts(settings, run.id) }
                .getOrDefault(emptyList())
                .filterNot { it.expired }
            if (artifacts.isEmpty()) {
                "$base Артефактов нет."
            } else {
                "$base Артефакты: " + artifacts.joinToString(", ") {
                    "${it.name} (${it.size / 1024 / 1024} МБ)"
                }
            }
        }

        "install" -> installLatest()

        else -> "Неизвестный инструмент «${action.tool}». Доступны: list_files, " +
            "read_file, write_file, build, status, install, finish."
    }

    private suspend fun installLatest(): String {
        val run = github.latestRun(settings) ?: return "Сборок ещё не было."
        if (run.status != "completed" || run.conclusion != "success") {
            return "Последняя сборка не готова: ${github.describeRun(run)}"
        }
        val artifact = github.artifacts(settings, run.id)
            .firstOrNull { !it.expired }
            ?: return "У сборки нет артефактов."
        val zip = File(context.cacheDir, "rose-artifact.zip")
        if (!github.downloadArtifact(settings, artifact.id, zip)) {
            return "Не смогла скачать артефакт."
        }
        val apk = ApkInstaller.unzipApk(context, zip)
            ?: return "В артефакте нет APK."
        return if (ApkInstaller.install(context, apk)) {
            "Скачала APK (${apk.length() / 1024 / 1024} МБ) и открыла установщик."
        } else {
            "APK скачала, но установщик не открылся. Разреши установку из Rose."
        }
    }

    private fun parse(raw: String): Action? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val json = runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull()
            ?: return null
        val tool = json.optString("tool").trim()
        if (tool.isBlank()) return null
        return Action(
            tool = tool,
            path = json.optString("path"),
            content = json.optString("content"),
            message = json.optString("message"),
        )
    }

    private fun progressText(action: Action): String = when (action.tool) {
        "list_files" -> "Смотрю файлы…"
        "read_file" -> "Читаю ${action.path}…"
        "write_file" -> "Пишу ${action.path}…"
        "build" -> "Запускаю сборку…"
        "status" -> "Смотрю статус сборки…"
        "install" -> "Забираю APK…"
        else -> "Делаю ${action.tool}…"
    }

    private fun prompt(settings: RoseSettings): String {
        val repo = settings.githubRepo.trim()
        val branch = settings.githubBranch.trim().ifBlank { "main" }
        return "Ты Rose, агент по коду. Работаешь с GitHub-репозиторием $repo, ветка $branch. " +
            "Человек не видит твоих мыслей, поэтому не пиши объяснений. На каждый шаг " +
            "верни РОВНО один JSON-объект без markdown и без текста вокруг. Формат: " +
            "{\"tool\":\"list_files\",\"path\":\".\"}. Инструменты: " +
            "list_files(path) — список файлов; read_file(path) — прочитать; " +
            "write_file(path, content, message) — создать или заменить файл и закоммитить; " +
            "build() — запустить сборку APK в Actions; status() — статус последней сборки; " +
            "install() — скачать готовый APK и открыть установщик; finish(message) — " +
            "закончить и коротко рассказать, что сделано. Правила: один инструмент за шаг; " +
            "сначала list_files и read_file, потом write_file; не выдумывай пути; " +
            "если правишь код, сохраняй стиль проекта; после правок вызови build() и " +
            "затем finish с честным итогом. Не обещай того, что не сделала."
    }

    companion object {
        const val MAX_STEPS = 12
        const val WORKFLOW = "android.yml"
    }
}
