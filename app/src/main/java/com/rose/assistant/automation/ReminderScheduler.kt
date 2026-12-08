package com.rose.assistant.automation

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.rose.assistant.data.ChatRepository
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.data.reminders.Reminder
import com.rose.assistant.data.reminders.ReminderRepeat
import com.rose.assistant.data.reminders.ReminderStore
import com.rose.assistant.data.reminders.TimeParser
import com.rose.assistant.voice.Voice

/**
 * Будильники напоминаний. Один pending intent на напоминание, request code
 * 10000+id. Повторы пересчитываются после срабатывания, поэтому перезагрузка
 * не теряет серию: BootReceiver заново ставит всё из базы.
 */
object ReminderScheduler {

    const val EXTRA_ID = "reminder_id"

    fun ensureScheduled(context: Context) {
        val store = ReminderStore(context)
        val now = System.currentTimeMillis()
        store.all().forEach { reminder ->
            if (!reminder.enabled) return@forEach
            val next = TimeParser.nextRepeat(reminder.at, reminder.repeat, now)
            if (next == null) {
                // Разовое напоминание из прошлого: чистим, чтобы не висело.
                store.delete(reminder.id)
            } else {
                if (next != reminder.at) store.setAt(reminder.id, next)
                schedule(context, reminder.copy(at = next), store)
            }
        }
    }

    fun schedule(
        context: Context,
        reminder: Reminder,
        store: ReminderStore = ReminderStore(context),
    ) {
        if (reminder.id <= 0) return
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = pendingIntent(context, reminder.id)
        manager.cancel(pending)
        if (!reminder.enabled) return

        val target = TimeParser.nextRepeat(reminder.at, reminder.repeat, System.currentTimeMillis())
            ?: return
        store.setAt(reminder.id, target)
        try {
            val exact = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()
            if (exact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pending)
            }
        } catch (_: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pending)
        }
    }

    fun cancel(context: Context, reminderId: Long) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        manager.cancel(pendingIntent(context, reminderId))
    }

    private fun pendingIntent(context: Context, reminderId: Long): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java)
            .putExtra(EXTRA_ID, reminderId)
        return PendingIntent.getBroadcast(
            context,
            10_000 + reminderId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(ReminderScheduler.EXTRA_ID, -1)
        if (id <= 0) return
        val pending = goAsync()
        Thread {
            try {
                ReminderAlarm.fire(context.applicationContext, id)
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/** Что происходит в момент срабатывания: уведомление, голос, повтор. */
object ReminderAlarm {

    fun fire(context: Context, id: Long) {
        val store = ReminderStore(context)
        val reminder = store.byId(id) ?: return
        if (!reminder.enabled) return
        val now = System.currentTimeMillis()
        // Пришло раньше времени: не будим человека зря, переставим будильник.
        if (reminder.at > now + 5000) {
            ReminderScheduler.schedule(context, reminder, store)
            return
        }

        RoseNotifications.postReminder(context, reminder.id, "Напоминание", reminder.text)
        runCatching {
            ChatRepository(context).insert(fromUser = false, text = "Напоминание: ${reminder.text}")
        }
        val settings = SettingsStore(context).load()
        if (settings.readReminders) {
            runCatching { Voice.speak(context, settings, reminder.text) }
        }
        store.markFired(reminder.id, now)

        val next = TimeParser.nextRepeat(reminder.at, reminder.repeat, now)
        if (next != null && reminder.repeat != ReminderRepeat.NONE) {
            store.setAt(reminder.id, next)
            ReminderScheduler.schedule(context, reminder.copy(at = next), store)
        } else {
            store.delete(reminder.id)
        }
    }
}
