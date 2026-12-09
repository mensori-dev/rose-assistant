package com.rose.assistant.api

import android.util.Base64
import com.rose.assistant.data.RoseSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class GitHubEntry(val path: String, val name: String, val type: String)

data class GitHubRun(
    val id: Long,
    val status: String,
    val conclusion: String,
    val createdAt: String,
    val htmlUrl: String,
)

data class GitHubArtifact(val id: Long, val name: String, val size: Long, val expired: Boolean)

class GitHubException(message: String) : Exception(message)

/**
 * GitHub API для вайбкодинга с телефона: читать и писать файлы, запускать
 * сборку в Actions, забирать готовый APK. Всё через обычный HTTPS, без SDK.
 */
class GitHubClient {

    suspend fun list(settings: RoseSettings, path: String): List<GitHubEntry> =
        withContext(Dispatchers.IO) {
            val raw = path.trim().trim('/')
            val clean = if (raw == "." || raw == "./") "" else raw
            val suffix = if (clean.isEmpty()) "" else "/${encodePath(clean)}"
            val url = "${base(settings)}/contents$suffix?ref=${branch(settings)}"
            val (code, text) = request(settings, "GET", url)
            if (code == 404) return@withContext emptyList()
            if (code !in 200..299) throw fail(code, text)
            val array = runCatching { JSONArray(text) }.getOrNull() ?: return@withContext emptyList()
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                GitHubEntry(
                    path = item.optString("path"),
                    name = item.optString("name"),
                    type = item.optString("type"),
                )
            }
        }

    /** Публичный ли репозиторий. null значит «не нашли или нет прав». */
    suspend fun isPrivate(settings: RoseSettings): Boolean? = withContext(Dispatchers.IO) {
        val (code, text) = request(settings, "GET", base(settings))
        if (code !in 200..299) return@withContext null
        runCatching { JSONObject(text).optBoolean("private", false) }.getOrNull()
    }

    suspend fun readFile(settings: RoseSettings, path: String): String? =
        withContext(Dispatchers.IO) {
            val url = "${base(settings)}/contents/${encodePath(path.trim().trim('/'))}" +
                "?ref=${branch(settings)}"
            val (code, text) = request(settings, "GET", url)
            if (code == 404) return@withContext null
            if (code !in 200..299) throw fail(code, text)
            val objectValue = runCatching { JSONObject(text) }.getOrNull()
                ?: return@withContext null
            val encoded = objectValue.optString("content").replace("\n", "")
            if (encoded.isBlank()) return@withContext null
            runCatching {
                String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
            }.getOrNull()
        }

    /** Создаёт или обновляет файл одним коммитом. Возвращает sha коммита. */
    suspend fun writeFile(
        settings: RoseSettings,
        path: String,
        content: String,
        message: String,
    ): String? = withContext(Dispatchers.IO) {
        val clean = path.trim().trim('/')
        val sha = shaOf(settings, clean)
        val body = JSONObject().apply {
            put("message", message.take(200))
            put("content", Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
            put("branch", branch(settings))
            if (sha != null) put("sha", sha)
        }
        val url = "${base(settings)}/contents/${encodePath(clean)}"
        val (code, text) = request(settings, "PUT", url, body.toString())
        if (code !in 200..299) throw fail(code, text)
        runCatching { JSONObject(text).getJSONObject("commit").optString("sha") }.getOrNull()
    }

    /** Запускает сборку APK в GitHub Actions. */
    suspend fun dispatchBuild(settings: RoseSettings, workflow: String): Boolean =
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("ref", branch(settings)).toString()
            val url = "${base(settings)}/actions/workflows/$workflow/dispatches"
            val (code, text) = request(settings, "POST", url, body)
            if (code !in 200..299) throw fail(code, text)
            true
        }

    suspend fun latestRun(settings: RoseSettings): GitHubRun? = withContext(Dispatchers.IO) {
        val url = "${base(settings)}/actions/runs?branch=${branch(settings)}&per_page=1"
        val (code, text) = request(settings, "GET", url)
        if (code !in 200..299) throw fail(code, text)
        val runs = runCatching { JSONObject(text).getJSONArray("workflow_runs") }
            .getOrNull() ?: return@withContext null
        if (runs.length() == 0) return@withContext null
        val item = runs.getJSONObject(0)
        GitHubRun(
            id = item.optLong("id"),
            status = item.optString("status"),
            conclusion = item.optString("conclusion"),
            createdAt = item.optString("created_at"),
            htmlUrl = item.optString("html_url"),
        )
    }

    suspend fun artifacts(settings: RoseSettings, runId: Long): List<GitHubArtifact> =
        withContext(Dispatchers.IO) {
            val url = "${base(settings)}/actions/runs/$runId/artifacts"
            val (code, text) = request(settings, "GET", url)
            if (code !in 200..299) throw fail(code, text)
            val array = runCatching { JSONObject(text).getJSONArray("artifacts") }
                .getOrNull() ?: return@withContext emptyList()
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                GitHubArtifact(
                    id = item.optLong("id"),
                    name = item.optString("name"),
                    size = item.optLong("size_in_bytes"),
                    expired = item.optBoolean("expired"),
                )
            }
        }

    /** Скачивает zip артефакта: GitHub отдаёт 302 на подписанный адрес. */
    suspend fun downloadArtifact(
        settings: RoseSettings,
        artifactId: Long,
        target: File,
    ): Boolean = withContext(Dispatchers.IO) {
        val url = URL("${base(settings)}/actions/artifacts/$artifactId/zip")
        var connection = (url.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 20_000
            readTimeout = 120_000
            requestMethod = "GET"
            setRequestProperty("Authorization", "Bearer ${settings.githubToken.trim()}")
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        var code = connection.responseCode
        if (code in 300..399) {
            val location = connection.getHeaderField("Location")
            connection.disconnect()
            if (location.isNullOrBlank()) return@withContext false
            connection = (URL(location).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 180_000
                requestMethod = "GET"
            }
            code = connection.responseCode
        }
        if (code !in 200..299) {
            connection.disconnect()
            return@withContext false
        }
        target.parentFile?.mkdirs()
        val ok = runCatching {
            connection.inputStream.use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
        }.isSuccess
        connection.disconnect()
        ok && target.length() > 0
    }

    fun describeRun(run: GitHubRun): String {
        val state = when (run.status) {
            "queued" -> "в очереди"
            "in_progress" -> "собирается"
            "completed" -> when (run.conclusion) {
                "success" -> "собралось"
                "failure" -> "упало"
                "cancelled" -> "отменили"
                else -> run.conclusion.ifBlank { "закончилось" }
            }

            else -> run.status
        }
        val when_ = runCatching {
            val date = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                .parse(run.createdAt)
            SimpleDateFormat("HH:mm", Locale.US).format(Date(date?.time ?: 0L))
        }.getOrDefault("")
        return "Последняя сборка: $state${if (when_.isNotBlank()) " в $when_" else ""}."
    }

    private suspend fun shaOf(settings: RoseSettings, path: String): String? =
        withContext(Dispatchers.IO) {
            val url = "${base(settings)}/contents/${encodePath(path)}?ref=${branch(settings)}"
            val (code, text) = request(settings, "GET", url)
            if (code !in 200..299) return@withContext null
            runCatching { JSONObject(text).optString("sha") }.getOrNull()?.takeIf { it.isNotBlank() }
        }

    private fun request(
        settings: RoseSettings,
        method: String,
        url: String,
        body: String? = null,
    ): Pair<Int, String> {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 90_000
            doOutput = body != null
            setRequestProperty("Authorization", "Bearer ${settings.githubToken.trim()}")
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", USER_AGENT)
            if (body != null) {
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        return try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            code to text
        } catch (e: IOException) {
            throw GitHubException("Нет связи с GitHub: ${e.message ?: "сеть недоступна"}.")
        } finally {
            connection.disconnect()
        }
    }

    private fun fail(code: Int, text: String): GitHubException {
        val reason = runCatching { JSONObject(text).optString("message") }.getOrNull()
        val message = when {
            code == 401 -> "Токен GitHub не подошёл (401). Проверь его в настройках."
            code == 403 && text.contains("rate limit", true) ->
                "GitHub временно ограничил запросы (403). Подожди пару минут."

            code == 403 -> "GitHub не дал прав (403). Нужны Contents и Actions с правом записи."
            code == 404 -> "GitHub не нашёл репозиторий, ветку или файл (404). Проверь настройки."
            code == 409 || code == 422 -> "GitHub отказал в коммите (${code}). " +
                "Возможно, файл успели изменить; повтори."

            else -> "GitHub ответил ошибкой $code: ${reason ?: text.take(200)}"
        }
        return GitHubException(message)
    }

    private fun base(settings: RoseSettings): String {
        val repo = settings.githubRepo.trim()
        if (repo.count { it == '/' } != 1) {
            throw GitHubException("Репозиторий укажи как owner/name, например mensori-dev/rose-assistant.")
        }
        return "https://api.github.com/repos/$repo"
    }

    private fun branch(settings: RoseSettings): String =
        URLEncoder.encode(settings.githubBranch.trim().ifBlank { "main" }, "UTF-8")

    private fun encodePath(path: String): String =
        path.split('/').joinToString("/") { segment ->
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }

    private companion object {
        const val USER_AGENT = "Rose/0.7 (personal assistant)"
    }
}
