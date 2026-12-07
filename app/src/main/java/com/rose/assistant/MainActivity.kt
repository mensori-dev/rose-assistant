package com.rose.assistant

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.rose.assistant.automation.BatchScheduler
import com.rose.assistant.inbox.RoseNotificationListener
import com.rose.assistant.ui.RoseApp
import com.rose.assistant.ui.theme.RoseTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        BatchScheduler.ensureScheduled(this)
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
        setContent {
            RoseTheme {
                RoseApp()
            }
        }
    }
}
