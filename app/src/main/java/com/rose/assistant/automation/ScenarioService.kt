package com.rose.assistant.automation

import android.app.KeyguardManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import com.rose.assistant.CrashLog
import com.rose.assistant.agent.RoseAgent
import com.rose.assistant.api.ChatClient
import com.rose.assistant.data.ChatRepository
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.voice.Voice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Фоновый прогон сценария по будильнику. Тихий обход по уведомлениям работает
 * всегда; полный проход по экрану только когда телефон разблокирован, иначе
 * честно пишет в итог, что он пропущен.
 */
class ScenarioService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getLongExtra(ScenarioScheduler.EXTRA_ID, -1) ?: -1
        if (id <= 0) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (id in running) {
            stopSelf()
            return START_NOT_STICKY
        }
        running += id
        val progress = RoseNotifications.watchProgress(this, "Rose: обход", "Проверяю сообщения…")
        try {
            ServiceCompat.startForeground(
                this,
                RoseNotifications.ID_WATCH,
                progress,
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else {
                    0
                },
            )
        } catch (_: Exception) {
            // Система запретила foreground: обход всё равно выполним.
        }

        scope.launch {
            try {
                run(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CrashLog.write("watch", "обход $id: $e")
                runCatching {
                    val chat = ChatRepository(this@ScenarioService)
                    val text = "Обход не получился: ${e.message ?: "неизвестная ошибка"}."
                    // Одна и та же ошибка каждые полчаса — это шум, а не помощь.
                    if (chat.last()?.text != text) {
                        chat.insert(fromUser = false, text = text)
                    }
                }
            } finally {
                running -= id
                ServiceCompat.stopForeground(this@ScenarioService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun run(id: Long) {
        val store = ScenarioStore(this)
        val scenario = store.byId(id) ?: return
        if (!scenario.enabled) return

        val now = System.currentTimeMillis()
        if (!ScenarioSchedule.isInWindow(now, scenario.windowStart, scenario.windowEnd)) {
            // Окно закрыто: последнюю проверку не сдвигаем, иначе события
            // выпадут из следующего отчёта. Просто ставим следующий будильник.
            ScenarioScheduler.schedule(this, store.byId(id) ?: scenario, store)
            return
        }

        val settings = SettingsStore(this).load()
        val chat = ChatRepository(this)
        var report = ScenarioRunner(this).buildReport(scenario, now)
        var status = "ok"
        var lastResult = report.short()

        val wantsScreen = scenario.deepPass || scenario.type == ScenarioType.TASK
        val task = scenario.task.ifBlank { ScenarioRunner.DEFAULT_DEEP_TASK }
        if (wantsScreen) {
            when {
                !canUseScreen() -> {
                    // Не шумим уведомлением каждые полчаса: просто фиксируем факт.
                    status = "skip"
                    lastResult += " Полный проход пропущен: телефон закрыт."
                }

                !settings.isConfigured -> {
                    status = "skip"
                    lastResult += " Полный проход пропущен: не заполнен ключ API."
                }

                !RoseEyes.isEnabled(this) -> {
                    status = "skip"
                    lastResult += " Полный проход пропущен: нет доступа к экрану."
                }

                else -> {
                    val steps = when {
                        scenario.intervalMinutes <= 0 -> 20
                        settings.agentMaxSteps <= 0 -> 20
                        else -> minOf(settings.agentMaxSteps, 20)
                    }
                    val agentResult = runCatching {
                        RoseAgent(this, settings, ChatClient(), "ses_rose_watch_$id", steps)
                            .run(task = task, onProgress = {}, onStepDone = {})
                    }.getOrElse { error ->
                        if (error is CancellationException) throw error
                        "Полный проход не получился: ${error.message ?: "ошибка"}"
                    }
                    report = report.copy(deepNote = agentResult.takeIf { WatchNotes.isNews(it) })
                    lastResult = report.short()
                }
            }
        }

        if (report.hasNews) {
            val text = report.text()
            chat.insert(
                fromUser = false,
                text = text,
                kind = KIND_REPORT,
                payload = report.payload(),
            )
            RoseNotifications.postWatch(this, "Rose: обход", report.short())
            if (settings.readDigest) {
                Voice.speak(this, settings, report.voice())
            }
        }

        store.markRun(id, now, status, lastResult)
        ScenarioScheduler.schedule(this, store.byId(id) ?: scenario, store)
    }

    private fun canUseScreen(): Boolean {
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!power.isInteractive) return false
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return !keyguard.isKeyguardLocked
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private companion object {
        const val KIND_REPORT = "report"

        /** Один сценарий не должен идти параллельно сам с собой. */
        val running = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
    }
}
