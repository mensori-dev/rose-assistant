package com.rose.assistant.automation

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import com.rose.assistant.ui.IslandService
import com.rose.assistant.wake.WakeWordService
import java.util.Calendar

object BatchScheduler {

    private const val REQ_MORNING = 7001
    private const val REQ_EVENING = 7002

    fun ensureScheduled(context: Context) {
        scheduleAt(context, 9, 30, REQ_MORNING)
        scheduleAt(context, 17, 0, REQ_EVENING)
    }

    private fun scheduleAt(context: Context, hour: Int, minute: Int, requestCode: Int) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now.timeInMillis) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        val intent = Intent(context, BatchAlarmReceiver::class.java)
            .putExtra("channel", "wa")
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            val exact = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()
            if (exact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.timeInMillis, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.timeInMillis, pending)
            }
        } catch (e: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.timeInMillis, pending)
        }
    }
}

class BatchAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val channel = intent.getStringExtra("channel") ?: "wa"
        val service = Intent(context, BatchService::class.java).putExtra("channel", channel)
        ContextCompat.startForegroundService(context, service)
        BatchScheduler.ensureScheduled(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            -> {
                BatchScheduler.ensureScheduled(context)
                ScenarioScheduler.ensureScheduled(context)
                ReminderScheduler.ensureScheduled(context)
                DigestScheduler.ensureScheduled(context)
                FollowUpScheduler.ensureScheduled(context)
                WakeWordService.startIfEnabled(context)
                IslandService.startIfEnabled(context)
            }
        }
    }
}
