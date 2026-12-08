package com.rose.assistant.ui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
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
import com.rose.assistant.UiMessage
import com.rose.assistant.data.ISLAND_LIMIT
import com.rose.assistant.data.ISLAND_MINIMAL
import com.rose.assistant.data.ISLAND_ROSE
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Островок Rose поверх других приложений. Свёрнутый режим это компактный
 * маскот и одна строка статуса. Тап раскрывает мини-чат: прозрачная панель
 * со всей историей, полем ввода и микрофоном. Команды уходят в общий
 * RoseViewModel, поэтому основное приложение открывать не нужно.
 */
class IslandService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager

    private var root: FrameLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var avatar: AvatarView? = null
    private var mascotView: MascotView? = null
    private var statusView: TextView? = null
    private var stopView: TextView? = null
    private var progressView: ProgressView? = null
    private var stepView: TextView? = null
    private var progressRow: LinearLayout? = null
    private var chatList: LinearLayout? = null
    private var scroll: ScrollView? = null
    private var input: EditText? = null
    private var panelView: LinearLayout? = null
    private var observer: Job? = null
    private var roamJob: Job? = null
    private var hideJob: Job? = null
    private var expanded = false
    private var inForeground = false
    private var settings = RoseSettings()
    private var state: UiState? = null
    private var lastNotification = ""
    private var lastMessageId = -1L
    private var userScrolledUp = false
    private var roamPausedUntil = 0L
    private var lastIslandX = -1f
    private var lastIslandY = -1f
    private var lastRoamKey = ""

    private val rose: RoseViewModel
        get() = (application as RoseApplication).rose

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        settings = SettingsStore(this).load()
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
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
            inForeground = true
            true
        } catch (t: Throwable) {
            stopSelf()
            false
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
            gravity = Gravity.TOP or Gravity.START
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
        container.setBackgroundColor(0x00000000)
        container.setOnClickListener(null)
        container.setOnKeyListener(null)
        container.isFocusableInTouchMode = false
        container.clearFocus()
        avatar = null
        mascotView = null
        statusView = null
        stopView = null
        progressView = null
        stepView = null
        progressRow = null
        chatList = null
        scroll = null
        input = null
        panelView = null

        if (expanded) buildExpanded(container) else buildCollapsed(container)
        updateWindow()
        state?.let { applyState(it) }
        setupRoam()
    }

    private fun mascotSize(): Int = when (settings.islandSize.coerceIn(0, 2)) {
        0 -> dp(26)
        1 -> dp(36)
        else -> dp(48)
    }

    private fun panelWidth(): Int = when (settings.islandSize.coerceIn(0, 2)) {
        0 -> dp(292)
        1 -> dp(330)
        else -> dp(372)
    }

    private fun makeMascot(): View {
        val size = mascotSize()
        val view = if (settings.islandStyle == ISLAND_ROSE) {
            AvatarView(this).also { avatar = it }
        } else {
            MascotView(this, if (settings.islandStyle == ISLAND_MINIMAL) ISLAND_MINIMAL else ISLAND_LIMIT)
                .also { mascotView = it }
        }
        view.layoutParams = LinearLayout.LayoutParams(size, size)
        return view
    }

    private fun buildCollapsed(container: FrameLayout) {
        val width = panelWidth().coerceAtMost(screenWidth() - dp(12))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(panelColor(), 22f, 0xFF5A1A28.toInt())
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            setOnTouchListener(DragTouch())
        }
        panelView = panel

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        panel.addView(row)
        row.addView(makeMascot())

        val text = label("На связи", size = if (settings.islandSize == 0) 11f else 12f).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(7), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        statusView = text
        row.addView(text)

        val stop = roundIcon("■") { rose.requestStop() }.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                marginStart = dp(4)
            }
            visibility = View.GONE
        }
        stopView = stop
        row.addView(stop)

        val progress = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(5) }
        }
        progressRow = progress
        val bar = ProgressView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(4), 1f)
        }
        progressView = bar
        progress.addView(bar)
        val step = label("", 9f, 0xFFC9B2B8.toInt()).apply {
            setPadding(dp(7), 0, dp(2), 0)
        }
        stepView = step
        progress.addView(step)
        panel.addView(progress)

        container.setOnClickListener(null)
        container.addView(panel)
        panel.alpha = 0f
        panel.animate().alpha(1f).setDuration(160).start()
        container.post { applyPosition() }
    }

    private fun buildExpanded(container: FrameLayout) {
        userScrolledUp = false
        lastMessageId = -1L
        container.setBackgroundColor(0x55000000)
        container.setOnClickListener { closeChat() }
        container.isFocusableInTouchMode = true
        container.requestFocus()
        container.setOnKeyListener { _, keyCode, event ->
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK && event.action == android.view.KeyEvent.ACTION_UP) {
                closeChat()
                true
            } else {
                false
            }
        }

        val width = panelWidth().coerceAtMost(screenWidth() - dp(24))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(panelColor(), 22f, 0xFF5A1A28.toInt())
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = FrameLayout.LayoutParams(
                width,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                topMargin = dp(34)
            }
            setOnClickListener { }
        }
        container.addView(panel)
        panelView = panel
        panel.alpha = 0f
        panel.translationY = -dp(18).toFloat()
        panel.animate().alpha(1f).translationY(0f).setDuration(180).start()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(makeMascot())
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(9), 0, dp(6), 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titles.addView(label("ROSE", 10f, 0xFFE24A64.toInt()))
        val status = label("На связи", 12f, 0xFFF1E4E7.toInt()).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        statusView = status
        titles.addView(status)
        header.addView(titles)
        header.addView(
            label("■", 14f, 0xFFE24A64.toInt()).apply {
                setPadding(dp(6), 0, dp(2), 0)
                visibility = View.GONE
                setOnClickListener { rose.requestStop() }
            }.also { stopView = it },
        )
        header.addView(label("×", 22f, 0xFFC9B2B8.toInt()).apply {
            setPadding(dp(10), 0, dp(6), dp(6))
            setOnClickListener { closeChat() }
        })
        panel.addView(header)

        val scroller = ScrollView(this).apply {
            val height = when (settings.islandSize.coerceIn(0, 2)) {
                0 -> dp(220)
                1 -> dp(280)
                else -> dp(340)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                height,
            ).apply { topMargin = dp(6) }
            setOnScrollChangeListener { _, _, _, _, _ ->
                userScrolledUp = canScrollVertically(1)
            }
        }
        scroll = scroller
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        chatList = list
        scroller.addView(list)
        panel.addView(scroller)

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
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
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
        row.addView(roundIcon("↑") { send(field.text.toString()) })
        row.addView(roundIcon("🎤") { startListening() })
        panel.addView(row)

        panel.addView(
            label("Вся история. Основной чат открывать не надо.", 9f, 0xFF7A6068.toInt())
                .apply { setPadding(dp(2), dp(5), 0, 0) },
        )
    }

    private fun openChat() {
        if (expanded) return
        expanded = true
        hideJob?.cancel()
        roamJob?.cancel()
        build()
        root?.post { input?.requestFocus() }
    }

    private fun closeChat() {
        if (!expanded) return
        input?.clearFocus()
        runCatching {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(root?.windowToken, 0)
        }
        expanded = false
        build()
        scheduleAutoHide()
    }

    private fun send(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        if (rose.status == RoseStatus.THINKING) return
        if (!rose.settings.isConfigured) {
            rose.onSendText(clean)
            return
        }
        input?.setText("")
        closeChat()
        rose.onSendText(clean)
    }

    private fun startListening() {
        closeChat()
        rose.onIslandMic()
    }

    /** Перетаскивание свёрнутой пилюли. Тап без движения открывает мини-чат. */
    private inner class DragTouch : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var moved = false

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            val lp = params ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                    roamJob?.cancel()
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) moved = true
                    if (moved) {
                        val view = root ?: return true
                        val width = view.width
                        val height = view.height
                        lp.x = (startX + dx).toInt()
                            .coerceIn(0, (screenWidth() - width).coerceAtLeast(0))
                        lp.y = (startY + dy).toInt()
                            .coerceIn(0, (screenHeight() - height).coerceAtLeast(0))
                        runCatching { windowManager.updateViewLayout(view, lp) }
                    }
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        savePosition()
                        roamPausedUntil = System.currentTimeMillis() + 120_000
                    } else {
                        openChat()
                    }
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    if (moved) savePosition()
                    return true
                }
            }
            return false
        }
    }

    private fun savePosition() {
        val view = root ?: return
        val lp = params ?: return
        val width = view.width.coerceAtLeast(1)
        val height = view.height.coerceAtLeast(1)
        val centerX = (lp.x + width / 2f) / screenWidth().coerceAtLeast(1)
        val topY = lp.y.toFloat() / screenHeight().coerceAtLeast(1)
        rose.setIslandPosition(centerX.coerceIn(0f, 1f), topY.coerceIn(0f, 1f))
        settings = settings.copy(
            islandX = centerX.coerceIn(0f, 1f),
            islandY = topY.coerceIn(0f, 1f),
        )
    }

    private fun applyPosition() {
        val view = root ?: return
        val lp = params ?: return
        if (expanded) return
        val width = view.width.coerceAtLeast(1)
        val height = view.height.coerceAtLeast(1)
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = (screenWidth() * settings.islandX - width / 2f).toInt()
            .coerceIn(0, (screenWidth() - width).coerceAtLeast(0))
        lp.y = (screenHeight() * settings.islandY).toInt()
            .coerceIn(0, (screenHeight() - height).coerceAtLeast(0))
        runCatching { windowManager.updateViewLayout(view, lp) }
    }

    private fun updateWindow() {
        val view = root ?: return
        val lp = params ?: return
        if (expanded) {
            lp.width = WindowManager.LayoutParams.MATCH_PARENT
            lp.height = WindowManager.LayoutParams.MATCH_PARENT
            lp.x = 0
            lp.y = 0
            lp.flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        } else {
            lp.width = WindowManager.LayoutParams.WRAP_CONTENT
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT
            lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
        }
        runCatching { windowManager.updateViewLayout(view, lp) }
        if (!expanded) view.post { applyPosition() }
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
                    narration = rose.narration,
                    messages = rose.messages,
                    settings = rose.settings,
                    taskActive = rose.taskActive,
                    taskStep = rose.taskStep,
                    taskMax = rose.taskMax,
                )
            }.distinctUntilChanged().collect { state ->
                runCatching { applyState(state) }
                    .onFailure { com.rose.assistant.CrashLog.write("island", "state failed: $it") }
            }
        }
    }

    private fun applyState(newState: UiState) {
        state = newState
        val styleChanged = newState.settings.islandStyle != settings.islandStyle ||
            newState.settings.islandSize != settings.islandSize ||
            newState.settings.islandShowReply != settings.islandShowReply
        settings = newState.settings
        if (styleChanged) {
            build()
            return
        }
        panelView?.background = rounded(panelColor(), 22f, 0xFF5A1A28.toInt())

        // Пилюля фиксированной ширины, а позицию пересчитываем только когда
        // она реально поменялась. Раньше пересчёт шёл на каждый тик состояния
        // (шаг, фраза, даже уровень громкости), и от длинных статусов пилюля
        // ползла по экрану.
        val moved = settings.islandX != lastIslandX || settings.islandY != lastIslandY
        lastIslandX = settings.islandX
        lastIslandY = settings.islandY
        if (!expanded && moved) applyPosition()

        val text = statusText(newState)
        statusView?.text = text
        val emotion = emotionFor(newState)
        val level = if (newState.status == RoseStatus.SPEAKING) newState.level else 0f
        avatar?.setState(emotion, level, settings.islandAnimate)
        mascotView?.setState(emotion, level, settings.islandAnimate)

        // Режим задачи: полоска шагов и кнопка стоп. В простое лишнего нет.
        val working = newState.taskActive
        val busy = working || newState.status != RoseStatus.IDLE
        stopView?.visibility = if (busy) View.VISIBLE else View.GONE
        progressRow?.visibility = if (working) View.VISIBLE else View.GONE
        val bounded = working && newState.taskMax > 0
        progressView?.visibility = if (bounded) View.VISIBLE else View.GONE
        progressView?.fraction = if (newState.taskMax > 0) {
            newState.taskStep.toFloat() / newState.taskMax
        } else {
            0f
        }
        progressView?.invalidate()
        stepView?.text = if (newState.taskMax > 0) {
            "шаг ${newState.taskStep} из ${newState.taskMax}"
        } else {
            "шаг ${newState.taskStep}"
        }

        val notifText = if (newState.status == RoseStatus.LISTENING) "Слушаю…" else text
        updateNotification(notifText)

        if (expanded) {
            val lastId = newState.messages.lastOrNull()?.id ?: -1L
            if (lastId != lastMessageId) {
                lastMessageId = lastId
                renderChat(newState)
            }
        }

        if (expanded && newState.status == RoseStatus.IDLE &&
            !newState.lastReply.isNullOrBlank()
        ) {
            scheduleAutoHide()
        } else {
            hideJob?.cancel()
        }

        // Прогулки перезапускаем только при смене настроек, а не на каждый тик.
        val roamKey = "${settings.islandRoam}|${settings.islandStyle}|$expanded"
        if (roamKey != lastRoamKey) {
            lastRoamKey = roamKey
            setupRoam()
        }
    }

    private fun statusText(state: UiState): String {
        if (state.status == RoseStatus.SPEAKING && state.narration.isNotBlank()) {
            return state.narration
        }
        if (!state.banner.isNullOrBlank()) return state.banner
        return when (state.status) {
            RoseStatus.LISTENING ->
                if (state.partial.isBlank()) "Слушаю…" else state.partial
            RoseStatus.THINKING -> "Думаю…"
            RoseStatus.SPEAKING ->
                state.narration.ifBlank {
                    if (settings.islandShowReply) {
                        state.lastReply.orEmpty().ifBlank { "Говорю…" }
                    } else {
                        "Говорю…"
                    }
                }
            RoseStatus.IDLE ->
                if (settings.islandShowReply) {
                    state.lastReply.orEmpty().ifBlank { "На связи" }
                } else {
                    "На связи"
                }
        }
    }

    private fun emotionFor(state: UiState): AvatarEmotion = when (state.status) {
        RoseStatus.LISTENING -> AvatarEmotion.LISTENING
        RoseStatus.THINKING -> AvatarEmotion.THINKING
        RoseStatus.SPEAKING -> AvatarEmotion.TALKING
        else -> emotionOf(state.lastReply.orEmpty())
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

    private fun renderChat(state: UiState) {
        val list = chatList ?: return
        list.removeAllViews()
        val messages = state.messages
        for (message in messages) {
            list.addView(messageRow(message))
        }
        if (!userScrolledUp) {
            scroll?.post { scroll?.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun messageRow(message: UiMessage): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (message.fromUser) Gravity.END else Gravity.START
            setPadding(0, dp(2), 0, dp(2))
        }
        val bubble = TextView(this).apply {
            text = message.text.ifBlank {
                if (message.image != null) "[фото]" else "…"
            }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(if (message.fromUser) 0xFFFFE9EE.toInt() else 0xFFF1E4E7.toInt())
            background = rounded(
                if (message.fromUser) 0xFF6E0D20.toInt() else 0xFF231317.toInt(),
                13f,
                if (message.fromUser) 0xFF9E1230.toInt() else 0xFF3A1A24.toInt(),
            )
            setPadding(dp(9), dp(6), dp(9), dp(6))
            maxWidth = panelWidth() - dp(54)
        }
        row.addView(bubble)
        return row
    }

    private fun scheduleAutoHide() {
        if (settings.islandAutoHide <= 0) {
            hideJob?.cancel()
            return
        }
        hideJob?.cancel()
        hideJob = scope.launch {
            delay(settings.islandAutoHide * 1000L)
            if (input?.hasFocus() == true || input?.text?.isNotBlank() == true) return@launch
            if (expanded) closeChat()
        }
    }

    private fun setupRoam() {
        roamJob?.cancel()
        if (!settings.islandRoam || settings.islandStyle != ISLAND_LIMIT || expanded) return
        roamJob = scope.launch {
            while (isActive) {
                delay(Random.nextLong(20_000L, 40_000L))
                if (expanded || !settings.islandRoam) continue
                if (System.currentTimeMillis() < roamPausedUntil) continue
                if (rose.status != RoseStatus.IDLE) continue
                val view = root ?: continue
                val width = view.width
                val height = view.height
                if (width <= 0 || height <= 0) continue
                val marginX = dp(12)
                val topY = dp(44)
                val bottomY = (screenHeight() - height - dp(90)).coerceAtLeast(topY)
                val x = Random.nextBoolean().let { if (it) marginX else screenWidth() - width - marginX }
                val y = Random.nextBoolean().let { if (it) topY else bottomY }
                animateTo(
                    x.coerceIn(0, (screenWidth() - width).coerceAtLeast(0)),
                    y.coerceIn(0, (screenHeight() - height).coerceAtLeast(0)),
                )
            }
        }
    }

    private suspend fun animateTo(targetX: Int, targetY: Int) {
        val view = root ?: return
        val lp = params ?: return
        if (expanded) return
        val startX = lp.x
        val startY = lp.y
        val steps = 18
        for (index in 1..steps) {
            val fraction = index / steps.toFloat()
            lp.x = (startX + (targetX - startX) * fraction).toInt()
            lp.y = (startY + (targetY - startY) * fraction).toInt()
            runCatching { windowManager.updateViewLayout(view, lp) }
            delay(45)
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

    private fun panelColor(): Int {
        val alpha = (settings.islandOpacity.coerceIn(0.5f, 1f) * 240).toInt()
        return (alpha shl 24) or 0x0D070A
    }

    private fun label(text: String, size: Float, color: Int = 0xFFF1E4E7.toInt()) =
        TextView(this).apply {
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

    private fun screenWidth(): Int = resources.displayMetrics.widthPixels
    private fun screenHeight(): Int = resources.displayMetrics.heightPixels

    private fun dp(value: Int): Int = dp(value.toFloat())
    private fun dp(value: Float): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value,
        resources.displayMetrics,
    ).roundToInt()

    override fun onDestroy() {
        inForeground = false
        observer?.cancel()
        roamJob?.cancel()
        hideJob?.cancel()
        scope.cancel()
        root?.let { view -> runCatching { windowManager.removeView(view) } }
        root = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private data class UiState(
        val status: RoseStatus,
        val partial: String,
        val banner: String?,
        val level: Float,
        val narration: String,
        val messages: List<UiMessage>,
        val settings: RoseSettings,
        val taskActive: Boolean,
        val taskStep: Int,
        val taskMax: Int,
    ) {
        val lastReply: String?
            get() = messages.lastOrNull { !it.fromUser }?.text
    }

    /** Тонкая полоска прогресса шагов задачи. */
    private inner class ProgressView(context: android.content.Context) : View(context) {
        var fraction = 0f
        private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x2EFFFFFF }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE24A64.toInt() }

        override fun onDraw(canvas: Canvas) {
            val h = height.toFloat()
            if (h <= 0f) return
            val r = h / 2f
            canvas.drawRoundRect(0f, 0f, width.toFloat(), h, r, r, track)
            val w = width * fraction.coerceIn(0f, 1f)
            if (w >= h) canvas.drawRoundRect(0f, 0f, w, h, r, r, fill)
        }
    }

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
            start(context)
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
