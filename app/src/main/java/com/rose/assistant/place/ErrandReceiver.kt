package com.rose.assistant.place

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.rose.assistant.MainActivity
import com.rose.assistant.R

/**
 * Кнопки при поручении: «Сделал» и «Позже». Живут в уведомлении, потому что
 * это дешёвый и надёжный способ спросить, не отвлекая открытым приложением.
 */
class ErrandReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        if (id <= 0L) return
        val store = ErrandStore(context)
        when (intent.action) {
            ACTION_DONE -> {
                store.markDone(id)
                cancel(context, id)
            }
            ACTION_LATER -> {
                store.postpone(id)
                cancel(context, id)
            }
        }
    }

    companion object {
        const val ACTION_DONE = "com.rose.assistant.errand.DONE"
        const val ACTION_LATER = "com.rose.assistant.errand.LATER"
        private const val EXTRA_ID = "id"
        private const val CHANNEL = "rose_errand"

        fun notify(context: Context, errand: ErrandStore.Errand) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager != null && manager.getNotificationChannel(CHANNEL) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL,
                        "Поручения рядом",
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ),
                )
            }
            val open = PendingIntent.getActivity(
                context,
                errand.id.toInt(),
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val done = PendingIntent.getBroadcast(
                context,
                errand.id.toInt(),
                Intent(context, ErrandReceiver::class.java)
                    .setAction(ACTION_DONE)
                    .putExtra(EXTRA_ID, errand.id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val later = PendingIntent.getBroadcast(
                context,
                errand.id.toInt() + 1,
                Intent(context, ErrandReceiver::class.java)
                    .setAction(ACTION_LATER)
                    .putExtra(EXTRA_ID, errand.id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val place = ErrandParser.placeName(errand.category)
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Ты собирался в $place")
                .setContentText(errand.title.take(120))
                .setContentIntent(open)
                .setAutoCancel(true)
                .addAction(0, "Сделал", done)
                .addAction(0, "Позже", later)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .build()
            runCatching {
                NotificationManagerCompat.from(context).notify(notificationId(errand.id), notification)
            }
        }

        fun cancel(context: Context, id: Long) {
            runCatching { NotificationManagerCompat.from(context).cancel(notificationId(id)) }
        }

        private fun notificationId(id: Long): Int = 7400 + (id % 1000).toInt()
    }
}
