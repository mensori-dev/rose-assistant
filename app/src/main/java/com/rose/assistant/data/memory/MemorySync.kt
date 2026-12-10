package com.rose.assistant.data.memory

import android.content.Context
import com.rose.assistant.CrashLog
import com.rose.assistant.api.GitHubClient
import com.rose.assistant.api.GitHubException
import com.rose.assistant.data.MemoryStore
import com.rose.assistant.data.RoseSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MemorySyncResult(
    val ok: Boolean,
    val message: String,
    val changed: Boolean = false,
)

/**
 * Память Rose в приватном GitHub-репозитории. Локальная копия остаётся
 * главной: сеть только дополняет её и сохраняет копию, а не решает за человека.
 *
 * Факты сливаются объединением, резюме берётся свежее, дневник — по дням.
 * Публичный репозиторий не трогаем: личное туда не пишем.
 */
class MemorySync(
    context: Context,
    private val client: GitHubClient = GitHubClient(),
) {

    private val appContext = context.applicationContext
    private val prefs = context.getSharedPreferences("rose_memory_sync", Context.MODE_PRIVATE)

    @Volatile private var checkedRepo: String? = null

    /** Pull и push не ходят в сеть одновременно: иначе sha и факты разъезжаются. */
    private val mutex = Mutex()

    suspend fun pull(
        settings: RoseSettings,
        memory: MemoryStore,
        episodes: EpisodeStore,
        threads: StoryThreadStore,
    ): MemorySyncResult = mutex.withLock {
        pullNow(settings, memory, episodes, threads)
    }

    private suspend fun pullNow(
        settings: RoseSettings,
        memory: MemoryStore,
        episodes: EpisodeStore,
        threads: StoryThreadStore,
    ): MemorySyncResult = withContext(Dispatchers.IO) {
        val target = target(settings)
            ?: return@withContext MemorySyncResult(true, skipReason(settings))
        try {
            checkPrivate(target) ?: return@withContext MemorySyncResult(
                false,
                "Репозиторий памяти не найден или закрыт. Проверь имя и токен.",
            )

            var changed = false

            // Факты: чужое дополняем, но только если оно свежее локального.
            val factsRaw = client.readFile(target, MemoryFiles.FACTS_PATH).orEmpty()
            val remoteFacts = MemoryFiles.parseFacts(factsRaw)
            val localFacts = memory.facts()
            val remoteFactsAt = MemoryFiles.updatedAt(factsRaw)
            val takeRemoteFacts = remoteFacts.isNotEmpty() && (
                localFacts.isEmpty() ||
                    remoteFactsAt > memory.factsUpdatedAt() ||
                    remoteFactsAt == 0L
                )
            if (takeRemoteFacts) {
                val merged = MemoryFiles.mergeFacts(localFacts, remoteFacts)
                if (merged != localFacts) changed = true
                // Даже если новых фактов нет, забираем свежую дату: иначе
                // каждый запуск снова считал бы чужую копию новее своей.
                memory.replaceFacts(merged)
            }

            // Резюме: побеждает более свежее. Файл без даты считаем ручной правкой.
            val summaryRaw = client.readFile(target, MemoryFiles.SUMMARY_PATH).orEmpty()
            val remoteSummary = MemoryFiles.parseSummary(summaryRaw)
            if (remoteSummary != null && remoteSummary.second.isNotBlank()) {
                val same = remoteSummary.second == memory.summary()
                val fresher = remoteSummary.first > memory.summaryUpdatedAt() ||
                    remoteSummary.first == 0L
                if (fresher) {
                    if (!same) changed = true
                    memory.replaceSummary(remoteSummary.second, remoteSummary.first)
                }
            }

            // Дневник: забираем только текущий месяц и только недостающие дни.
            val month = MemoryFiles.monthKey(System.currentTimeMillis())
            var added = 0
            val episodesRaw = client.readFile(target, MemoryFiles.episodesPath(month)).orEmpty()
            MemoryFiles.parseEpisodes(episodesRaw).forEach { episode ->
                if (episode.day.startsWith(month) && !episodes.has(episode.day)) {
                    episodes.save(episode.day, episode.summary)
                    added++
                }
            }
            if (added > 0) changed = true

            // Сюжеты: незакрытые нити и счётчики возвратов.
            val threadsRaw = client.readFile(target, MemoryFiles.THREADS_PATH).orEmpty()
            val remoteThreads = StoryThreadStore.parse(threadsRaw)
            if (remoteThreads.isNotEmpty()) {
                val merged = StoryThreadStore.merge(threads.all(), remoteThreads)
                if (merged != threads.all()) {
                    changed = true
                    threads.replaceAll(merged)
                }
            }

            MemorySyncResult(
                ok = true,
                message = if (changed) "Память обновлена из GitHub" else "Память на месте",
                changed = changed,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: GitHubException) {
            MemorySyncResult(false, e.message ?: "GitHub не ответил.")
        } catch (e: Exception) {
            CrashLog.write("memory", "pull failed: ${e.message ?: e.javaClass.simpleName}")
            MemorySyncResult(false, "Не получилось прочитать память: ${e.message ?: "ошибка"}")
        }
    }

    suspend fun push(
        settings: RoseSettings,
        memory: MemoryStore,
        episodes: EpisodeStore,
        threads: StoryThreadStore,
    ): MemorySyncResult = mutex.withLock {
        pushNow(settings, memory, episodes, threads)
    }

    private suspend fun pushNow(
        settings: RoseSettings,
        memory: MemoryStore,
        episodes: EpisodeStore,
        threads: StoryThreadStore,
    ): MemorySyncResult = withContext(Dispatchers.IO) {
        val target = target(settings)
            ?: return@withContext MemorySyncResult(true, skipReason(settings))
        try {
            checkPrivate(target) ?: return@withContext MemorySyncResult(
                false,
                "Репозиторий памяти не найден или закрыт. Проверь имя и токен.",
            )

            val stamp = SimpleDateFormat("dd.MM HH:mm", Locale.US).format(Date())
            var sent = 0

            sent += putIfChanged(
                target,
                MemoryFiles.FACTS_PATH,
                MemoryFiles.renderFacts(memory.facts(), memory.factsUpdatedAt()),
                "Rose: факты $stamp",
            )
            sent += putIfChanged(
                target,
                MemoryFiles.SUMMARY_PATH,
                MemoryFiles.renderSummary(memory.summary(), memory.summaryUpdatedAt()),
                "Rose: резюме $stamp",
            )
            if (threads.all().isNotEmpty()) {
                sent += putIfChanged(
                    target,
                    MemoryFiles.THREADS_PATH,
                    StoryThreadStore.render(threads.all()),
                    "Rose: сюжеты $stamp",
                )
            }

            // Её канон и выросшие вкусы: один файл, без координат и секретов.
            runCatching {
                val self = com.rose.assistant.data.self.SelfStore(appContext)
                val markdown = self.renderMarkdown()
                if (markdown.isNotBlank()) {
                    sent += putIfChanged(
                        target,
                        MemoryFiles.ROSE_PATH,
                        markdown,
                        "Rose: о себе $stamp",
                    )
                }
            }.onFailure { CrashLog.write("memory", "rose.md: $it") }

            val byMonth = episodes.all(90).groupBy { it.day.take(7) }
            byMonth.forEach { (month, days) ->
                sent += putIfChanged(
                    target,
                    MemoryFiles.episodesPath(month),
                    MemoryFiles.renderEpisodes(month, days.sortedBy { it.day }),
                    "Rose: дневник $month $stamp",
                )
            }

            // Очищенные месяцы дописываем пустыми, чтобы дневник не вернулся.
            pendingClearedMonths().forEach { month ->
                val result = runCatching {
                    client.writeFile(
                        target,
                        MemoryFiles.episodesPath(month),
                        MemoryFiles.renderEpisodes(month, emptyList()),
                        "Rose: дневник $month очищен $stamp",
                    )
                }
                if (result.isSuccess) {
                    forgetClearedMonth(month)
                    sent++
                }
            }

            MemorySyncResult(
                ok = true,
                message = if (sent > 0) "Память сохранена в GitHub" else "В GitHub уже свежая копия",
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: GitHubException) {
            MemorySyncResult(false, e.message ?: "GitHub не принял запись.")
        } catch (e: Exception) {
            CrashLog.write("memory", "push failed: ${e.message ?: e.javaClass.simpleName}")
            MemorySyncResult(false, "Не получилось сохранить память: ${e.message ?: "ошибка"}")
        }
    }

    /** Месяцы, которые человек очистил: их надо стереть и в GitHub. */
    fun rememberClearedMonths(months: Collection<String>) {
        if (months.isEmpty()) return
        val current = pendingClearedMonths() + months
        prefs.edit().putStringSet(KEY_CLEARED_MONTHS, current.toSet()).apply()
    }

    /** Нужен ли синк вообще: без токена и репозитория молчим, а не ругаемся. */
    fun isReady(settings: RoseSettings): Boolean =
        settings.memorySync && settings.githubToken.isNotBlank() && validRepo(settings.memoryRepo)

    private fun target(settings: RoseSettings): RoseSettings? {
        if (!settings.memorySync || !validRepo(settings.memoryRepo)) return null
        return settings.copy(githubRepo = settings.memoryRepo.trim())
    }

    private fun skipReason(settings: RoseSettings): String = when {
        !settings.memorySync -> "Синхронизация памяти выключена"
        !validRepo(settings.memoryRepo) -> "Укажи репозиторий памяти как owner/name"
        settings.githubToken.isBlank() -> "Нужен токен GitHub в настройках"
        else -> "Синхронизация не настроена"
    }

    private fun validRepo(repo: String): Boolean {
        val clean = repo.trim()
        return clean.count { it == '/' } == 1 && clean.none { it.isWhitespace() }
    }

    /** Проверяем приватность один раз за запуск: публичный репозиторий не трогаем. */
    private suspend fun checkPrivate(target: RoseSettings): Boolean? {
        val repo = target.githubRepo
        if (checkedRepo == repo) return true
        val private = client.isPrivate(target) ?: return null
        if (!private) {
            CrashLog.write("memory", "репозиторий $repo публичный, синк отменён")
            return null
        }
        checkedRepo = repo
        return true
    }

    private suspend fun putIfChanged(
        target: RoseSettings,
        path: String,
        content: String,
        message: String,
    ): Int {
        val hash = sha256(content)
        val key = "sha_$path"
        if (prefs.getString(key, null) == hash) return 0
        client.writeFile(target, path, content, message)
        prefs.edit().putString(key, hash).apply()
        return 1
    }

    private fun pendingClearedMonths(): Set<String> =
        prefs.getStringSet(KEY_CLEARED_MONTHS, emptySet()).orEmpty()

    private fun forgetClearedMonth(month: String) {
        val left = pendingClearedMonths() - month
        prefs.edit().putStringSet(KEY_CLEARED_MONTHS, left).apply()
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val KEY_CLEARED_MONTHS = "cleared_months"
    }
}

/**
 * Формат файлов памяти. Вынесен отдельно, чтобы проверять без Android
 * и не тащить сеть в юнит-тесты.
 */
object MemoryFiles {

    const val FACTS_PATH = "memory/facts.md"
    const val SUMMARY_PATH = "memory/summary.md"
    const val THREADS_PATH = "memory/threads.md"
    const val ROSE_PATH = "memory/rose.md"

    private val UPDATED = Regex("<!--\\s*updated:\\s*(\\d+)\\s*-->")
    private val DAY_HEADER = Regex("^##\\s+(\\d{4}-\\d{2}-\\d{2})\\s*$")

    fun monthKey(time: Long): String =
        SimpleDateFormat("yyyy-MM", Locale.US).format(Date(time))

    fun episodesPath(month: String): String = "memory/episodes/$month.md"

    fun updatedAt(markdown: String): Long =
        UPDATED.find(markdown)?.groupValues?.get(1)?.toLongOrNull() ?: 0L

    fun parseFacts(markdown: String): List<String> =
        markdown.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("<!--") }
            .map { it.removePrefix("- ").removePrefix("* ").trim() }
            .filter { it.isNotEmpty() }
            .toList()

    fun renderFacts(facts: List<String>, updatedAt: Long): String = buildString {
        append("<!-- updated: ").append(updatedAt).append(" -->\n")
        append("# Факты\n\n")
        facts.forEach { fact ->
            append("- ").append(fact.replace(Regex("\\s+"), " ").trim()).append('\n')
        }
    }

    fun parseSummary(markdown: String): Pair<Long, String>? {
        val body = markdown.substringAfter("# Резюме", "").trim()
        if (body.isBlank()) return null
        return updatedAt(markdown) to body
    }

    fun renderSummary(summary: String, updatedAt: Long): String = buildString {
        append("<!-- updated: ").append(updatedAt).append(" -->\n")
        append("# Резюме\n\n")
        append(summary.trim())
        append('\n')
    }

    fun parseEpisodes(markdown: String): List<Episode> {
        val result = ArrayList<Episode>()
        var day: String? = null
        val body = StringBuilder()
        fun flush() {
            val current = day ?: return
            val text = body.toString().trim()
            if (text.isNotEmpty()) result += Episode(current, text, 0L)
            body.clear()
        }
        markdown.lineSequence().forEach { line ->
            val match = DAY_HEADER.matchEntire(line.trim())
            if (match != null) {
                flush()
                day = match.groupValues[1]
            } else if (day != null && !line.trim().startsWith("<!--") && !line.startsWith("# ")) {
                body.append(line).append('\n')
            }
        }
        flush()
        return result
    }

    fun renderEpisodes(month: String, episodes: List<Episode>): String = buildString {
        append("# ").append(month).append('\n')
        episodes.forEach { episode ->
            append("\n## ").append(episode.day).append('\n')
            append(episode.summary.trim()).append('\n')
        }
    }

    /** Локальные факты остаются первыми, чужие дописываются без повторов. */
    fun mergeFacts(local: List<String>, remote: List<String>): List<String> {
        val result = ArrayList<String>(local)
        val seen = local.map { it.lowercase(Locale.ROOT) }.toHashSet()
        remote.forEach { fact ->
            val key = fact.lowercase(Locale.ROOT)
            if (key.isNotBlank() && seen.add(key)) result += fact
        }
        return result.takeLast(100)
    }
}
