package com.rose.assistant.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.RemoteViews
import com.rose.assistant.MainActivity
import com.rose.assistant.R
import com.rose.assistant.data.ChatRepository

/**
 * Виджет на главном экране: лицо Rose, её последняя фраза и тихий статус.
 * Тап открывает чат. Живые шаги и стоп живут в островке, здесь только лицо.
 */
class RoseWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        RoseWidget.update(context, appWidgetManager, appWidgetIds)
    }
}

object RoseWidget {

    private var faceCache: Bitmap? = null
    private var faceCacheSize = 0

    fun update(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val views = RemoteViews(context.packageName, R.layout.rose_widget)
        views.setImageViewBitmap(R.id.widget_face, face(context))
        views.setTextViewText(R.id.widget_text, statusText(context))

        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.widget_root, pending)
        manager.updateAppWidget(ids, views)
    }

    /** Обновить все виджеты Rose, если они стоят на экране. */
    fun refresh(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(
            ComponentName(context, RoseWidgetProvider::class.java),
        )
        if (ids.isNotEmpty()) update(context, manager, ids)
    }

    private fun face(context: Context): Bitmap {
        val size = (context.resources.displayMetrics.density * 72).toInt().coerceAtLeast(96)
        if (faceCacheSize == size) faceCache?.let { return it }
        val view = AvatarView(context).apply {
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            setState(AvatarEmotion.NEUTRAL, 0f, animate = false)
            measure(
                View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY),
            )
            layout(0, 0, size, size)
        }
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        faceCache = bitmap
        faceCacheSize = size
        return bitmap
    }

    private fun statusText(context: Context): String {
        val last = runCatching { ChatRepository(context).load(1).lastOrNull() }
            .getOrNull()
            ?: return "На связи"
        val clean = last.text.replace(Regex("\\s+"), " ").trim()
        if (clean.isBlank()) return "На связи"
        if (last.fromUser) return "Слушаю тебя"
        return clean.take(140)
    }
}
