package com.rose.assistant.automation

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.rose.assistant.data.ChatRepository
import com.rose.assistant.data.SalesRepository
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.data.local.PlannedMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.UUID

class BatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channel = intent?.getStringExtra("channel") ?: "wa"
        RoseNotifications.ensureChannel(this)
        val progress = RoseNotifications
            .builder(this, "Rose готовит партию", "Собираю персональные сообщения…")
            .setOngoing(true)
            .build()
        try {
            ServiceCompat.startForeground(
                this,
                RoseNotifications.ID_BATCH_PROGRESS,
                progress,
                if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        } catch (e: Exception) {
            // Если система запретила foreground, просто не показываем прогресс.
        }

        scope.launch {
            try {
                generate(channel)
            } catch (e: Exception) {
                val reason = e.message ?: "неизвестная ошибка"
                RoseNotifications.post(
                    this@BatchService,
                    RoseNotifications.ID_BATCH_FAILED,
                    "Партия не собралась",
                    reason,
                )
                try {
                    ChatRepository(this@BatchService).insert(
                        fromUser = false,
                        text = "Не смогла собрать партию: $reason. Попробую в следующий раз.",
                    )
                } catch (_: Exception) {
                    // Запись в чат не должна мешать уведомлению об ошибке.
                }
            } finally {
                ServiceCompat.stopForeground(this@BatchService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun generate(channel: String) {
        val settings = SettingsStore(this).load()
        if (!settings.isConfigured) {
            RoseNotifications.post(
                this,
                RoseNotifications.ID_BATCH_EMPTY,
                "Rose ждёт ключ",
                "Открой настройки и вставь ключ OpenCode Go.",
            )
            return
        }
        val repo = SalesRepository(this)
        val limit = if (channel == "vk") 6 else 7
        val leads = repo.nextLeads(channel, limit)
        if (leads.isEmpty()) {
            RoseNotifications.post(
                this,
                RoseNotifications.ID_BATCH_EMPTY,
                "Свободных лидов нет",
                "Импортируй новую базу или добавь лидов вручную.",
            )
            return
        }
        val planner = BatchPlanner()
        val session = "ses_rose_batch_" + UUID.randomUUID().toString().replace("-", "")
        val planned = ArrayList<Pair<Long, String>>()
        for (lead in leads) {
            // Один упавший запрос не должен уносить всю партию: подставляем заготовку.
            val text = runCatching { planner.compose(settings, lead, session) }
                .getOrElse { planner.fallback(lead) }
            planned += lead.id to text
        }
        repo.createBatch(repo.todayKey(), planned.map { PlannedMessage(it.first, it.second) })
        ChatRepository(this).insert(
            fromUser = false,
            text = "Собрала партию на сегодня: ${planned.size} сообщений. " +
                "Проверь тексты в «Работа» → «Партии» и отправляй.",
        )
        RoseNotifications.post(
            this,
            RoseNotifications.ID_BATCH_READY,
            "Партия готова: ${planned.size}",
            "Открой Rose, «Работа» → «Партии», проверь тексты и отправляй.",
        )
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
