package com.rose.assistant.automation

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.rose.assistant.CrashLog
import com.rose.assistant.data.ChatRepository
import com.rose.assistant.data.SalesRepository
import com.rose.assistant.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Второй заход: берёт молчунов, которым пора напомнить о себе, и кладёт
 * готовые черновики в «Ждут решения». Сама ничего не отправляет.
 */
class FollowUpService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manual = intent?.getBooleanExtra("manual", false) ?: false
        RoseNotifications.ensureChannel(this)
        val progress = RoseNotifications
            .builder(this, "Rose готовит второй заход", "Собираю мягкие напоминания…")
            .setOngoing(true)
            .build()
        try {
            ServiceCompat.startForeground(
                this,
                RoseNotifications.ID_FOLLOWUP_PROGRESS,
                progress,
                if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        } catch (_: Exception) {
            // Без foreground всё равно попробуем собрать черновики.
        }

        scope.launch {
            try {
                generate(manual)
            } catch (e: Exception) {
                CrashLog.write("followup", "сбой: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                ServiceCompat.stopForeground(this@FollowUpService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun generate(manual: Boolean) {
        val settings = SettingsStore(this).load()
        if (!manual && !settings.followUpAuto) return
        if (!settings.isConfigured) return

        val repo = SalesRepository(this)
        val leads = repo.followUps(limit = 20)
            .filterNot { it.lead.phone.isNullOrBlank() || repo.hasPendingApproval(it.lead.id) }
            .take(5)
        if (leads.isEmpty()) return

        val planner = BatchPlanner()
        val session = "ses_rose_followup_" + UUID.randomUUID().toString().replace("-", "")
        var made = 0
        for (followUp in leads) {
            val lead = followUp.lead
            val text = runCatching { planner.composeFollowUp(settings, lead, session) }
                .getOrElse { planner.fallbackFollowUp(lead) }
            repo.addApproval(lead.id, text, "Второй заход")
            made++
        }
        if (made == 0) return

        val text = "Собрала второй заход: $made " +
            DigestBuilder.plural(made, "черновик", "черновика", "черновиков") +
            " в «Работа» → «Отчёты» → «Ждут решения». Проверь и отправь."
        ChatRepository(this).insert(fromUser = false, text = text)
        RoseNotifications.post(
            this,
            RoseNotifications.ID_FOLLOWUP_DRAFT,
            "Второй заход: $made",
            text,
        )
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
