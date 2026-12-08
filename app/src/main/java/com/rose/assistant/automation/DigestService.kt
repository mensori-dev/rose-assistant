package com.rose.assistant.automation

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.rose.assistant.CrashLog
import com.rose.assistant.data.ChatRepository
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.voice.Voice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Утренняя сводка по будильнику: пишет в чат, шлёт уведомление и, если
 * включено, проговаривает. Голос из фона режут некоторые прошивки, поэтому
 * уведомление и запись в чат остаются всегда.
 */
class DigestService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        RoseNotifications.ensureChannel(this)
        val progress = RoseNotifications
            .builder(this, "Rose", "Собираю утреннюю сводку…")
            .setOngoing(true)
            .build()
        try {
            ServiceCompat.startForeground(
                this,
                RoseNotifications.ID_DIGEST_PROGRESS,
                progress,
                if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        } catch (_: Exception) {
            // Система не дала foreground: сводку всё равно попробуем собрать.
        }

        scope.launch {
            try {
                build()
            } catch (e: Exception) {
                CrashLog.write("digest", "сбой: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                ServiceCompat.stopForeground(this@DigestService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun build() {
        val settings = SettingsStore(this).load()
        if (!settings.digestEnabled) return
        if (DigestGate.wasSentToday(this)) return
        val text = DigestBuilder.collect(this)
        if (text.isBlank()) return

        ChatRepository(this).insert(fromUser = false, text = text)
        DigestGate.markSent(this)
        RoseNotifications.post(
            this,
            RoseNotifications.ID_DIGEST,
            "Rose: сводка на день",
            text,
        )
        if (settings.readDigest) {
            runCatching { Voice.speak(this, settings, text) }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
