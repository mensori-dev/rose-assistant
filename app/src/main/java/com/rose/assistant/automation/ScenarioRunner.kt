package com.rose.assistant.automation

import android.content.Context
import com.rose.assistant.data.SalesRepository
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.data.local.LeadStatus
import com.rose.assistant.inbox.InboxLog
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Собирает отчёт обхода из двух источников: журнала уведомлений (кто писал
 * с прошлой проверки) и базы лидов (кто ждёт ответа, кто молчит). Никаких
 * догадок: если лида нет в базе, он попадёт в «писали», но не в «молчат».
 */
class ScenarioRunner(private val context: Context) {

    fun buildReport(
        scenario: Scenario,
        now: Long = System.currentTimeMillis(),
    ): WatchReport {
        val settings = SettingsStore(context).load()
        val packages = settings.monitoredPackages()
        val intervalMs = TimeUnit.MINUTES.toMillis(
            scenario.intervalMinutes.coerceAtLeast(5).toLong(),
        )
        val since = (scenario.lastRunAt ?: (now - intervalMs))
            .coerceAtLeast(now - TimeUnit.DAYS.toMillis(1))
            .coerceAtMost(now)

        val events = InboxLog(context)
            .since(since = since, until = now, packages = packages)
            .map { event ->
                WatchEvent(
                    app = labelFor(event.appLabel, event.packageName),
                    who = event.title.ifBlank { "Без имени" },
                    text = event.text,
                    at = event.postedAt,
                )
            }
            .distinctBy { it.who to it.text }
            .takeLast(12)

        val leads = runCatching { SalesRepository(context).listLeads(null, "") }
            .getOrDefault(emptyList())
        val waiting = leads.asSequence()
            .filter { lead ->
                val inAt = lead.lastInAt ?: return@filter false
                lead.status != LeadStatus.REFUSED &&
                    lead.status != LeadStatus.DEAD &&
                    (lead.lastOutAt != null || lead.status != LeadStatus.NEW) &&
                    now - inAt < TimeUnit.DAYS.toMillis(30)
            }
            .sortedByDescending { it.lastInAt }
            .map { it.name.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(8)
            .toList()
        val silent = leads.asSequence()
            .filter { lead ->
                val outAt = lead.lastOutAt ?: return@filter false
                val status = lead.status
                (status == LeadStatus.CONTACTED ||
                    status == LeadStatus.REPLIED ||
                    status == LeadStatus.WORKING) &&
                    (lead.lastInAt == null || outAt > lead.lastInAt) &&
                    now - outAt < TimeUnit.DAYS.toMillis(3)
            }
            .sortedByDescending { it.lastOutAt }
            .map { it.name.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(8)
            .toList()

        return WatchReport(
            since = since,
            until = now,
            events = events,
            waiting = waiting,
            silent = silent,
        )
    }

    private fun labelFor(stored: String, packageName: String): String {
        if (stored.isNotBlank()) return stored
        return when (packageName.lowercase(Locale.ROOT)) {
            "com.whatsapp", "com.whatsapp.w4b" -> "WhatsApp"
            "com.vkontakte.android", "com.vk.im", "com.vk.android.messages" -> "ВКонтакте"
            "org.telegram.messenger", "org.telegram.messenger.web" -> "Telegram"
            else -> packageName
        }
    }

    companion object {
        const val DEFAULT_DEEP_TASK =
            "Проверь личные сообщения в WhatsApp, ВКонтакте и на Кворке. " +
                "Кворк открывай действием url: https://kwork.ru/messages. " +
                "В каждом посмотри последние переписки и коротко скажи, кто написал " +
                "и кому нужно ответить. Ничего не отправляй."
    }
}
