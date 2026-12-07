package com.rose.assistant.ui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.snapshotFlow
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.rose.assistant.MainActivity
import com.rose.assistant.R
import com.rose.assistant.RoseApplication
import com.rose.assistant.RoseStatus
import com.rose.assistant.RoseViewModel
import com.rose.assistant.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Островок Rose поверх других приложений: лицо, статус и быстрый ввод команды.
 * Работает в одном процессе с приложением, поэтому команда уходит в тот же
 * RoseViewModel, даже когда экран Rose закрыт.
 */
class IslandService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager

    private var root: FrameLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var avatar: AvatarView? = null
    private var statusView: TextView? = null
    private var detailView: TextView? = null
    private var input: EditText? = null
    private var observer: Job? = null
    private var expanded = false
    private var lastNotification = ""
    private var lastState: UiState? = null
    @Volatile private var inForeground = false

    private val rose: RoseViewModel
        get() = (application as RoseApplication).rose

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!startForegroundCompat()) return START_NOT_STICKY
        if (root == null) addOverlay()
        observe()
        return START_STICKY
    }

    private fun startForegroundCompat(): Boolean {
        if (inForeground) return true
        val manager = getSystemService(NotificationManager::class.java)
        if (manager != null && manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Островок Rose", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Rose")
            .setContentText("На связи")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
            inForeground = true
            return true
        } catch (t: Throwable) {
            stopSelf()
            return false
        }
    }

    private fun addOverlay() {
        val container = FrameLayout(this)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(6)
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        root = container
        params = lp
        try {
            windowManager.addView(container, lp)
            build()
        } catch (t: Throwable) {
            stopSelf()
        }
    }

    private fun build() {
        val container = root ?: return
        container.removeAllViews()
        avatar = null
        statusView = null
        detailView = null

        val panel = LinearLayout(this).apply {
            orientation = if (expanded) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(
                if (expanded) 0xF00D070A.toInt() else 0xF00D070A.toInt(),
                24f,
                0xFF5A1A28.toInt(),
            )
            setPadding(dp(if (expanded) 14 else 6), dp(6), dp(if (expanded) 12 else 8), dp(6))
            if (expanded) {
                setOnClickListener(null)
            } else {
                setOnClickListener { setExpanded(true) }
            }
        }

        if (expanded) buildExpanded(panel) else buildCollapsed(panel)
        container.addView(panel)
        updateWindow()
        lastState?.let { applyState(it) }
    }

    private fun buildCollapsed(panel: LinearLayout) {
        val face = AvatarView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
        }
        avatar = face
        panel.addView(face)

        val text = label("На связи", 12f, 0xFFF1E4E7.toInt()).apply {
            maxWidth = dp(210)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(8), 0, dp(6), 0)
        }
        statusView = text
        panel.addView(text)

        panel.addView(
            roundIcon("🎤") { startListening() },
        )
    }

    private fun buildExpanded(panel: LinearLayout) {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val face = AvatarView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(58), dp(58))
        }
        avatar = face
        header.addView(face)

        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(6), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titles.addView(label("ROSE", 11f, 0xFFE24A64.toInt()))
        val status = label("На связи", 13f, 0xFFF1E4E7.toInt()).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        statusView = status
        titles.addView(status)
        header.addView(titles)

        header.addView(label("×", 22f, 0xFFC9B2B8.toInt()).apply {
            setPadding(dp(8), 0, dp(4), dp(6))
            setOnClickListener { setExpanded(false) }
        })
        panel.addView(header)

        val detail = label("", 12f, 0xFFC9B2B8.toInt()).apply {
            maxLines = 5
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(8), 0, dp(6))
        }
        detailView = detail
        panel.addView(detail)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        val field = EditText(this).apply {
            hint = "Напиши Rose…"
            setHintTextColor(0xFF7A6068.toInt())
            setTextColor(0xFFF4E6E9.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            inputType = InputType.TYPE_CLASS_TEXT
            maxLines = 1
            imeOptions = EditorInfo.IME_ACTION_SEND
            background = rounded(0xFF231317.toInt(), 18f, 0xFF4A202B.toInt())
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    send(this.text.toString())
                    true
                } else {
                    false
                }
            }
        }
        input = field
        row.addView(field)

        row.addView(
            roundIcon("↑") { send(field.text.toString()) },
        )
        row.addView(
            roundIcon("🎤") { startListening() },
        )
        panel.addView(row)

        panel.addView(
            label("«открой тикток и пролистай 10»", 10f, 0xFF7A6068.toInt()).apply {
                setPadding(dp(2), dp(6), 0, 0)
            },
        )
    }

    private fun setExpanded(value: Boolean) {
        if (expanded == value) return
        expanded = value
        build()
        if (value) {
            input?.requestFocus()
        }
    }

    private fun startListening() {
        setExpanded(false)
        rose.onIslandMic()
    }

    private fun send(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        input?.setText("")
        setExpanded(false)
        rose.onSendText(clean)
    }

    private fun observe() {
        if (observer?.isActive == true) return
        observer = scope.launch {
            snapshotFlow {
                UiState(
                    status = rose.status,
                    partial = rose.partial,
                    banner = rose.banner,
                    level = rose.level,
                    lastReply = rose.messages.lastOrNull { !it.fromUser }?.text.orEmpty(),
                )
            }.distinctUntilChanged().collect { applyState(it) }
        }
    }

    private fun applyState(state: UiState) {
        lastState = state
        val text = when {
            !state.banner.isNullOrBlank() -> state.banner
            state.status == RoseStatus.LISTENING ->
                if (state.partial.isBlank()) "Слушаю…" else state.partial
            state.status == RoseStatus.THINKING -> "Думаю…"
            state.status == RoseStatus.SPEAKING ->
                state.lastReply.ifBlank { "Говорю…" }
            else -> state.lastReply.ifBlank { "На связи" }
        }
        statusView?.text = text
        detailView?.text = state.lastReply
        val emotion = when (state.status) {
            RoseStatus.LISTENING -> AvatarEmotion.LISTENING
            RoseStatus.THINKING -> AvatarEmotion.THINKING
            RoseStatus.SPEAKING -> AvatarEmotion.TALKING
            else -> emotionOf(state.lastReply)
        }
        avatar?.setState(emotion, if (state.status == RoseStatus.SPEAKING) state.level else 0f)
        updateNotification(text)
    }

    private fun emotionOf(text: String): AvatarEmotion {
        val value = text.lowercase(Locale.ROOT)
        return when {
            HAPPY.any { value.contains(it) } -> AvatarEmotion.HAPPY
            SAD.any { value.contains(it) } -> AvatarEmotion.SAD
            ANGRY.any { value.contains(it) } -> AvatarEmotion.ANGRY
            else -> AvatarEmotion.NEUTRAL
        }
    }

    private fun updateNotification(text: String) {
        val short = text.lineSequence().firstOrNull().orEmpty().take(80)
        if (short == lastNotification) return
        lastNotification = short
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Rose")
            .setContentText(short)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .build()
        runCatching {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        }
    }

    private fun updateWindow() {
        val view = root ?: return
        val lp = params ?: return
        if (expanded) {
            lp.width = dp(330)
            lp.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        } else {
            lp.width = WindowManager.LayoutParams.WRAP_CONTENT
            lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
        }
        runCatching { windowManager.updateViewLayout(view, lp) }
    }

    private fun label(text: String, size: Float, color: Int) = TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        includeFontPadding = false
    }

    private fun roundIcon(symbol: String, onClick: () -> Unit) = TextView(this).apply {
        text = symbol
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(0xFFF4E6E9.toInt())
        gravity = Gravity.CENTER
        background = rounded(0xFF3A1220.toInt(), 18f, 0xFF6A2032.toInt())
        layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
            marginStart = dp(6)
        }
        setOnClickListener { onClick() }
    }

    private fun rounded(color: Int, radiusDp: Float, stroke: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    private fun dp(value: Int): Int = dp(value.toFloat())
    private fun dp(value: Float): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value,
        resources.displayMetrics,
    ).roundToInt()

    override fun onDestroy() {
        inForeground = false
        observer?.cancel()
        scope.cancel()
        root?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        root = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private data class UiState(
        val status: RoseStatus,
        val partial: String,
        val banner: String?,
        val level: Float,
        val lastReply: String,
    )

    companion object {
        private const val CHANNEL = "rose_island"
        private const val NOTIFICATION_ID = 7321

        private val HAPPY = listOf("рад", "смеш", "класс", "супер", "ура", "люблю", "хорошо")
        private val SAD = listOf("груст", "жаль", "плохо", "не получилось", "ошиб", "не нашла")
        private val ANGRY = listOf("бесит", "злюсь", "ненавиж", "достал", "надоел")

        fun startIfEnabled(context: Context) {
            val settings = SettingsStore(context).load()
            if (!settings.islandEnabled) return
            if (!Settings.canDrawOverlays(context)) return
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, IslandService::class.java),
                )
            } catch (_: Throwable) {
            }
        }

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, IslandService::class.java),
                )
            } catch (_: Throwable) {
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, IslandService::class.java))
        }
    }
}
