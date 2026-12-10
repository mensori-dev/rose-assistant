package com.rose.assistant.automation

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.rose.assistant.CrashLog
import com.rose.assistant.wake.WakeBootstrap

/**
 * Служба доступности: это и есть глаза и руки Rose. Система держит её живой,
 * Rose через [RoseEyes] читает экран и жмёт кнопки. Экран сам не обшаривает:
 * из событий берёт только смену активного окна, чтобы островок понимал
 * контекст (видео, игра, заметки). Дальше действует по команде.
 *
 * Любой сбой внутри службы пишем в журнал: Android в этом случае показывает
 * «Сервис работает некорректно» и отключает глаза, а без записи причину не
 * найти. Поэтому каждый вход обёрнут в try/catch.
 */
class RoseAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        try {
            super.onServiceConnected()
            RoseEyes.attach(this)
            CrashLog.write("eyes", "служба доступности подключена")
            // Служба доступности поднимается после загрузки сама: ещё одна
            // ступень, чтобы вернуть слух без открытия Rose.
            WakeBootstrap.onAccessibilityConnected(this)
        } catch (t: Throwable) {
            CrashLog.write("eyes", "onServiceConnected упал: $t")
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Намеренно минимум: фон не сканируем, но запоминаем пакет активного
        // окна. Это единственный сигнал, по которому островок решает, уместно
        // ли быть заметным. Имя пакета не логируется и никуда не пишется.
        try {
            if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                val pkg = event.packageName?.toString()
                if (!pkg.isNullOrBlank() && pkg != packageName && pkg != SYSTEM_UI) {
                    RoseEyes.reportForeground(pkg)
                }
            }
        } catch (t: Throwable) {
            CrashLog.write("eyes", "событие упало: $t")
        }
    }

    override fun onInterrupt() {
        try {
            RoseEyes.detach(this)
            CrashLog.write("eyes", "служба прервана системой")
        } catch (t: Throwable) {
            CrashLog.write("eyes", "onInterrupt упал: $t")
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        try {
            RoseEyes.detach(this)
            CrashLog.write("eyes", "служба отключена")
        } catch (t: Throwable) {
            CrashLog.write("eyes", "onUnbind упал: $t")
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        try {
            RoseEyes.detach(this)
        } catch (t: Throwable) {
            CrashLog.write("eyes", "onDestroy упал: $t")
        }
        super.onDestroy()
    }

    private companion object {
        /** Шторка и клавиатура не должны затирать контекст приложения под ними. */
        const val SYSTEM_UI = "com.android.systemui"
    }
}
