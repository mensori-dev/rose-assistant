package com.rose.assistant.inbox

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.rose.assistant.api.ChatClient
import com.rose.assistant.api.ChatMessage
import com.rose.assistant.automation.RoseNotifications
import com.rose.assistant.data.ChatRepository
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.SalesRepository
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.data.local.Channels
import com.rose.assistant.data.local.Lead
import com.rose.assistant.data.local.LeadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Calendar

class RoseNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = ChatClient()
    private val prefs by lazy { getSharedPreferences("rose_inbox", MODE_PRIVATE) }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val packageName = sbn.packageName ?: return
        val channel = when (packageName) {
            "com.whatsapp" -> Channels.WA
            "com.vk.im", "com.vk.android.messages", "com.vkontakte.android" -> Channels.VK
            else -> return
        }
        val notification = sbn.notification ?: return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() || text.isBlank() || title == text) return

        val replyAction = notification.actions?.firstOrNull { !it.remoteInputs.isNullOrEmpty() }
        scope.launch {
            try {
                handle(channel, title, text, replyAction)
            } catch (e: Exception) {
                // Тихо: уведомление не должно ронять службу.
            }
        }
    }

    private suspend fun handle(
        channel: String,
        title: String,
        text: String,
        replyAction: Notification.Action?,
    ) {
        val repo = SalesRepository(this)
        val lead = findLead(repo, title)
            ?: run {
                val id = repo.insertLead(
                    name = title,
                    phone = extractPhone(title),
                    city = "",
                    niche = "",
                    notes = "",
                    source = "inbox",
                )
                repo.lead(id)
            }
            ?: return

        if (lead.status == LeadStatus.REFUSED || lead.status == LeadStatus.DEAD) return
        repo.markInbound(lead.id, text, channel)
        val chat = ChatRepository(this)
        val quote = text.replace(Regex("\\s+"), " ").trim().take(160)

        val settings = SettingsStore(this).load()
        if (settings.apiKey.isBlank()) {
            chat.insert(
                false,
                "Пишет ${lead.name}: «$quote». Ключ API не настроен, ответить не могу.",
            )
            return
        }
        if (isQuietHours()) {
            chat.insert(
                false,
                "Пишет ${lead.name}: «$quote». Ночь, не отвечаю. Утром разберусь.",
            )
            return
        }
        if (recentlyAutoReplied(lead.id)) {
            chat.insert(
                false,
                "Пишет ${lead.name}: «$quote». Это второе сообщение подряд, отвечу чуть позже.",
            )
            return
        }

        val draft = runCatching { composeReply(settings, repo, lead, text) }.getOrNull() ?: return
        if (draft.isBlank()) return

        if (isUnsafe(draft)) {
            repo.addApproval(lead.id, draft, "Цена, срок или обещание: нужно твоё слово")
            chat.insert(
                false,
                "Пишет ${lead.name}: «$quote». Цену и сроки сама не отвечаю, " +
                    "черновик ждёт тебя в «Работа» → «Отчёты».",
            )
            if (!isQuietHours()) {
                RoseNotifications.post(
                    this,
                    idFor(lead.id),
                    "Ждёт решения: ${lead.name}",
                    draft,
                )
            }
            return
        }

        val sent = replyAction?.let { sendReply(it, draft) } ?: false
        if (sent) {
            repo.markOutbound(lead.id, draft, channel)
            markAutoReplied(lead.id)
            chat.insert(
                false,
                "Пишет ${lead.name}: «$quote». Ответила: «${draft.take(200)}».",
            )
            RoseNotifications.post(this, idFor(lead.id), "Ответила: ${lead.name}", draft)
        } else {
            repo.addApproval(lead.id, draft, "Готовый ответ: не смогла отправить сама")
            chat.insert(
                false,
                "Пишет ${lead.name}: «$quote». Ответ готов, но сама отправить не смогла, " +
                    "ждёт тебя в «Работа» → «Отчёты».",
            )
            if (!isQuietHours()) {
                RoseNotifications.post(
                    this,
                    idFor(lead.id),
                    "Ответ ждёт: ${lead.name}",
                    draft,
                )
            }
        }
    }

    private fun findLead(repo: SalesRepository, title: String): Lead? {
        val digits = title.filter { it.isDigit() }
        if (digits.length >= 10) {
            repo.findLeadByPhone(digits)?.let { return it }
        }
        return repo.findLeadByName(title)
    }

    private suspend fun composeReply(
        settings: RoseSettings,
        repo: SalesRepository,
        lead: Lead,
        incoming: String,
    ): String {
        val history = repo.messages(lead.id, 8).map { message ->
            ChatMessage(
                role = if (message.direction == "out") "assistant" else "user",
                content = message.text,
            )
        }
        val system = "Ты Rose, ассистент разработчика сайтов. Отвечаешь клиентам коротко, " +
            "по-русски, живо, без канцелярита. Без цены, сроков, скидок и обещаний. " +
            "Не выдумывай факты. Одно-два предложения."
        val prompt = "Клиент ответил: \"$incoming\". Напиши короткий ответ по делу, " +
            "уточни задачу и предложи показать пример. Верни только текст сообщения."
        val reply = client.complete(
            settings = settings,
            history = listOf(ChatMessage("system", system)) + history + ChatMessage("user", prompt),
            sessionId = "ses_rose_inbox_${lead.id}",
        )
        return reply.trim().trim('"').replace(Regex("\\s+"), " ").take(400)
    }

    private fun isUnsafe(text: String): Boolean {
        val lower = text.lowercase()
        return listOf(
            "₽", "руб", "цена", "стоим", "срок", "оплат", "предоплат",
            "гарант", "скидк", "договор", "предоплата",
        ).any { lower.contains(it) }
    }

    private fun sendReply(action: Notification.Action, text: String): Boolean {
        val remoteInputs = action.remoteInputs ?: return false
        if (remoteInputs.isEmpty()) return false
        return try {
            val intent = Intent()
            val results = Bundle().apply {
                remoteInputs.forEach { putCharSequence(it.resultKey, text) }
            }
            RemoteInput.addResultsToIntent(remoteInputs, intent, results)
            action.actionIntent.send(this, 0, intent)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun extractPhone(title: String): String? {
        var digits = title.filter { it.isDigit() }
        if (digits.length == 11 && digits.startsWith("8")) digits = "7" + digits.drop(1)
        if (digits.length == 10) digits = "7$digits"
        return digits.takeIf { it.length in 11..15 }
    }

    private fun isQuietHours(): Boolean {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour >= 22 || hour < 9
    }

    private fun recentlyAutoReplied(leadId: Long): Boolean {
        val last = prefs.getLong("last_auto_$leadId", 0L)
        return System.currentTimeMillis() - last < 10 * 60 * 1000
    }

    private fun markAutoReplied(leadId: Long) {
        prefs.edit().putLong("last_auto_$leadId", System.currentTimeMillis()).apply()
    }

    private fun idFor(leadId: Long): Int = (9000 + (leadId % 1000)).toInt()
}
