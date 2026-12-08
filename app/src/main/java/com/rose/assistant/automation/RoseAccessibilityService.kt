package com.rose.assistant.automation

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.rose.assistant.CrashLog

/**
 * Служба доступности: это и есть глаза и руки Rose. Система держит её живой,
 * Rose через [RoseEyes] читает экран и жмёт кнопки. Ничего не делает без
 * команды: события окна только принимает, сам экран не обшаривает.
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
        } catch (t: Throwable) {
            CrashLog.write("eyes", "onServiceConnected упал: $t")
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Намеренно пусто: Rose действует по команде, а не следит фоном.
        // Падение здесь тоже пишем: система считает службу сломанной.
        try {
            event?.packageName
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
}
