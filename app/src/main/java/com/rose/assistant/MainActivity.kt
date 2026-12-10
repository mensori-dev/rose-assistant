package com.rose.assistant

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.rose.assistant.automation.BatchScheduler
import com.rose.assistant.automation.DigestScheduler
import com.rose.assistant.automation.FollowUpScheduler
import com.rose.assistant.automation.ReminderScheduler
import com.rose.assistant.automation.ScenarioScheduler
import com.rose.assistant.inbox.RoseNotificationListener
import com.rose.assistant.ui.IslandService
import com.rose.assistant.ui.RoseApp
import com.rose.assistant.ui.theme.RoseTheme
import com.rose.assistant.wake.WakeBootstrap
import com.rose.assistant.place.PlaceService

class MainActivity : ComponentActivity() {

    private var wakeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        BatchScheduler.ensureScheduled(this)
        ScenarioScheduler.ensureScheduled(this)
        ReminderScheduler.ensureScheduled(this)
        DigestScheduler.ensureScheduled(this)
        FollowUpScheduler.ensureScheduled(this)
        WakeBootstrap.onActivityVisible(this)
        // После обновления APK слушатель уведомлений иногда не поднимается сам.
        try {
            NotificationListenerService.requestRebind(
                ComponentName(this, RoseNotificationListener::class.java),
            )
        } catch (_: Exception) {
            // Не критично: если система не дала, слушатель поднимется сам.
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
        if (intent?.getBooleanExtra(EXTRA_WAKE, false) == true) {
            wakeTick++
        }
        setContent {
            RoseTheme {
                RoseApp(
                    wakeTick = wakeTick,
                    vm = (application as RoseApplication).rose,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        IslandService.startIfEnabled(this)
        PlaceService.startIfEnabled(this)
        // Открытое приложение это гарантированный момент для микрофона:
        // если слух срезался после перезагрузки, здесь он поднимется.
        WakeBootstrap.onActivityVisible(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_WAKE, false)) {
            wakeTick++
        }
    }

    private companion object {
        const val EXTRA_WAKE = "wake"
    }
}
