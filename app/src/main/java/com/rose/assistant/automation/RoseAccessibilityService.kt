package com.rose.assistant.automation

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.rose.assistant.CrashLog

/**
 * Служба доступности: это и есть глаза и руки Rose. Система держит её живой,
 * Rose через [RoseEyes] читает экран и жмёт кнопки. Ничего не делает без
 * команды: события окна только принимает, сам экран не обшаривает.
 */
class RoseAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        RoseEyes.attach(this)
        CrashLog.write("eyes", "служба доступности подключена")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Намеренно пусто: Rose действует по команде, а не следит фоном.
    }

    override fun onInterrupt() {
        RoseEyes.detach(this)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        RoseEyes.detach(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        RoseEyes.detach(this)
        super.onDestroy()
    }
}
