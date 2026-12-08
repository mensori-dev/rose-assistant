package com.rose.assistant.automation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.rose.assistant.MainActivity
import com.rose.assistant.R

object RoseNotifications {

    const val CHANNEL_AUTO = "rose_auto"
    const val CHANNEL_WATCH = "rose_watch"
    const val CHANNEL_REMINDERS = "rose_reminders"
    const val ID_BATCH_READY = 41
    const val ID_BATCH_PROGRESS = 40
    const val ID_BATCH_EMPTY = 42
    const val ID_BATCH_FAILED = 43
    const val ID_WATCH = 44
    const val ID_DIGEST = 45
    const val ID_DIGEST_PROGRESS = 46
    const val ID_FOLLOWUP_DRAFT = 47
    const val ID_FOLLOWUP_PROGRESS = 48
    const val ID_REMINDER_BASE = 500

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = manager.getNotificationChannel(CHANNEL_AUTO)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_AUTO,
                "Автопилот Rose",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Партии, ответы и сводки"
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun builder(context: Context, title: String, text: String): NotificationCompat.Builder {
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context,
            title.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL_AUTO)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
    }

    fun post(context: Context, id: Int, title: String, text: String) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        NotificationManagerCompat.from(context).notify(id, builder(context, title, text).build())
    }

    /** Напоминание: громкое уведомление со звуком, отдельное на каждое. */
    fun postReminder(context: Context, reminderId: Long, title: String, text: String) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        ensureReminderChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context,
            ID_REMINDER_BASE + reminderId.toInt(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context)
            .notify(ID_REMINDER_BASE + (reminderId % 1000).toInt(), notification)
    }

    fun ensureReminderChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_REMINDERS) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_REMINDERS,
                    "Напоминания",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "«Напомни в 18:30 …»: уведомление и голос"
                    enableVibration(true)
                },
            )
        }
    }

    /** Тихий обход: без звука, одно обновляемое уведомление вместо стопки. */
    fun postWatch(context: Context, title: String, text: String) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        ensureWatchChannel(context)
        val notification = watchBuilder(context, title, text)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(ID_WATCH, notification)
    }

    /** Прогресс обхода: тихий ongoing, потом его заменяет отчёт. */
    fun watchProgress(context: Context, title: String, text: String): Notification {
        ensureWatchChannel(context)
        return watchBuilder(context, title, text)
            .setOngoing(true)
            .build()
    }

    private fun watchBuilder(
        context: Context,
        title: String,
        text: String,
    ): NotificationCompat.Builder {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context,
            ID_WATCH,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL_WATCH)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setOnlyAlertOnce(true)
    }

    fun ensureWatchChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_WATCH) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_WATCH,
                    "Обход сообщений",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Тихие отчёты о том, кто написал"
                    setShowBadge(false)
                },
            )
        }
    }
}
