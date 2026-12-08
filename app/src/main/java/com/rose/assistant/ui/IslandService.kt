package com.rose.assistant.ui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.animation.ValueAnimator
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
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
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
import kotlin.math.sin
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
    private var waveView: WaveDotsView? = null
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
        running = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        settings = SettingsStore(this).load()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!startForegroundCompat()) return START_NOT_STICKY
        if (root == null) addOverlay()
        observe()
        if (intent?.action == ACTION_WAKE) wakeUp()
        return START_STICKY
    }

    /**
     * Слово «Роуз» без вырывания из приложения: пилюля оживает на камере,
     * слушает и отвечает голосом. Мини-чат не раскрываем.
     */
    private fun wakeUp() {
        hideJob?.cancel()
        popPill()
        root?.post { rose.onIslandMic() }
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
        waveView = null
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

    /** Ширина свёрнутой пилюли: размер плюс подкрутка «шире/уже». */
    private fun collapsedWidth(): Int =
        (panelWidth() + dp(settings.islandWidthExtra))
            .coerceIn(dp(150), screenWidth() - dp(12))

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
        val width = collapsedWidth()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(pillColor(), 26f, pillStroke())
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            setOnClickListener { openChat() }
        }
        panelView = panel

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        panel.addView(row)
        row.addView(makeMascot())

        val wave = WaveDotsView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(20)).apply {
                marginStart = dp(6)
            }
            visibility = View.GONE
        }
        waveView = wave
        row.addView(wave)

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
        popCollapsed(panel)
        container.post { applyPosition() }
    }

    /** Пилюля выезжает из камеры: лёгкий перелёт, как у Dynamic Island. */
    private fun popCollapsed(panel: View) {
        panel.animate().cancel()
        panel.alpha = 0f
        panel.scaleX = 0.55f
        panel.scaleY = 0.55f
        panel.translationY = -dp(16).toFloat()
        panel.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(300)
            .setInterpolator(OvershootInterpolator(1.6f))
            .start()
    }

    /** Короткий пульс, когда слово «Роуз» услышано. */
    private fun popPill() {
        if (expanded) return
        val panel = panelView ?: return
        panel.animate().cancel()
        panel.scaleX = 0.65f
        panel.scaleY = 0.65f
        panel.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(340)
            .setInterpolator(OvershootInterpolator(2.2f))
            .start()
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
        panel.scaleX = 0.88f
        panel.scaleY = 0.88f
        panel.translationY = -dp(22).toFloat()
        panel.post {
            panel.pivotX = panel.width / 2f
            panel.pivotY = 0f
        }
        panel.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(260)
            .setInterpolator(OvershootInterpolator(1.3f))
            .start()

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

    private fun applyPosition() {
        val view = root ?: return
        val lp = params ?: return
        if (expanded) return
        val width = view.width.coerceAtLeast(1)
        val height = view.height.coerceAtLeast(1)
        lp.gravity = Gravity.TOP or Gravity.START
        val maxX = (screenWidth() - width).coerceAtLeast(0)
        val trimX = dp(settings.islandTrimX)
        val trimY = dp(settings.islandTrimY)
        if (settings.islandCameraHome) {
            // Дом — дырка фронтальной камеры. Центр берём у системы, поэтому
            // на Pixel 6a капсула садится ровно на пунш, а не «примерно сверху».
            // Верх ставим под вырезом: так она не закрывает часы и значки.
            val center = cutoutRect()?.centerX() ?: (screenWidth() / 2)
            val top = cutoutRect()?.bottom ?: statusBarHeight()
            lp.x = (center - width / 2 + trimX).coerceIn(0, maxX)
            lp.y = (top + trimY).coerceIn(-dp(24), (screenHeight() - height).coerceAtLeast(0))
        } else {
            lp.x = (screenWidth() * settings.islandX - width / 2f + trimX)
                .toInt().coerceIn(0, maxX)
            lp.y = (screenHeight() * settings.islandY + trimY)
                .toInt().coerceIn(0, (screenHeight() - height).coerceAtLeast(0))
        }
        runCatching { windowManager.updateViewLayout(view, lp) }
    }

    /** Высота статус-бара: запасной дом, если система не отдала вырез. */
    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(28)
    }

    /** Вырез камеры в экранных координатах, если система его отдаёт. */
    private fun cutoutRect(): android.graphics.Rect? {
        if (Build.VERSION.SDK_INT < 28) return null
        return try {
            val rects = root?.rootWindowInsets?.displayCutout?.boundingRects
                ?: return null
            // На телефонах с боковыми вырезами их несколько: берём самый
            // верхний и ближайший к центру, то есть фронтальную камеру.
            rects.minWithOrNull(
                compareBy<android.graphics.Rect>({ it.top }, { abs(it.centerX() - screenWidth() / 2) }),
            )
        } catch (t: Throwable) {
            null
        }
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
        val previous = state
        state = newState
        val styleChanged = newState.settings.islandStyle != settings.islandStyle ||
            newState.settings.islandSize != settings.islandSize ||
            newState.settings.islandShowReply != settings.islandShowReply
        val widthChanged = newState.settings.islandWidthExtra != settings.islandWidthExtra
        val positionChanged =
            newState.settings.islandCameraHome != settings.islandCameraHome ||
                newState.settings.islandTrimX != settings.islandTrimX ||
                newState.settings.islandTrimY != settings.islandTrimY
        settings = newState.settings
        if (styleChanged) {
            build()
            return
        }
        if (widthChanged && !expanded) {
            (panelView?.layoutParams as? FrameLayout.LayoutParams)?.let { params ->
                params.width = collapsedWidth()
                panelView?.layoutParams = params
            }
            panelView?.requestLayout()
            root?.post { applyPosition() }
        }
        if (positionChanged && !expanded) {
            root?.post { applyPosition() }
        }
        panelView?.background = rounded(pillColor(), 26f, pillStroke())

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
        // Пилюля дышит в такт голосу: и когда слушает, и когда говорит.
        val voiceLevel = if (newState.status == RoseStatus.LISTENING ||
            newState.status == RoseStatus.SPEAKING
        ) {
            newState.level
        } else {
            0f
        }
        avatar?.setState(emotion, voiceLevel, settings.islandAnimate)
        mascotView?.setState(emotion, voiceLevel, settings.islandAnimate)

        val listening = newState.status == RoseStatus.LISTENING
        waveView?.visibility = if (listening) View.VISIBLE else View.GONE
        waveView?.setLevel(if (listening) newState.level else 0f)

        if (listening && previous?.status != RoseStatus.LISTENING && !expanded) {
            popPill()
        }
        if (!expanded) {
            val target = if (listening || newState.status == RoseStatus.SPEAKING) {
                1f + voiceLevel.coerceIn(0f, 1f) * 0.12f
            } else {
                1f
            }
            panelView?.animate()
                ?.scaleX(target)
                ?.scaleY(target)
                ?.setDuration(110)
                ?.setInterpolator(null)
                ?.start()
        }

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
        val roamKey = "${settings.islandRoam}|${settings.islandStyle}|" +
            "${settings.islandCameraHome}|$expanded"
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
        if (!settings.islandRoam || settings.islandCameraHome ||
            settings.islandStyle != ISLAND_LIMIT || expanded
        ) {
            return
        }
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

    /**
     * Свёрнутая пилюля дома на камере почти чёрная: сливается с пуншем, как
     * Dynamic Island. Вне камеры — обычный тёмно-винный цвет панели.
     */
    private fun pillColor(): Int {
        if (!settings.islandCameraHome) return panelColor()
        val alpha = (settings.islandOpacity.coerceIn(0.5f, 1f) * 255).toInt()
        return (alpha shl 24) or 0x07050A
    }

    private fun pillStroke(): Int =
        if (settings.islandCameraHome) 0xFF201A26.toInt() else 0xFF5A1A28.toInt()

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
        running = false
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

    /** Живые точки громкости внутри пилюли: дышат в такт голосу. */
    private inner class WaveDotsView(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF5C74.toInt() }
        private var level = 0f
        private var clock = 0f
        private val ticker = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1200
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                clock = it.animatedValue as Float
                invalidate()
            }
        }

        fun setLevel(value: Float) {
            level = value.coerceIn(0f, 1f)
            invalidate()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (!ticker.isStarted) ticker.start()
        }

        override fun onDetachedFromWindow() {
            ticker.cancel()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val h = height.toFloat()
            val w = width.toFloat()
            if (h <= 0f || w <= 0f) return
            val power = level
            val count = 5
            val step = w / (count + 1)
            paint.alpha = (90 + 150 * power).toInt().coerceIn(0, 255)
            for (index in 0 until count) {
                val phase = sin(clock * 6.28f + index * 0.9f) * 0.5f + 0.5f
                val radius = w * (0.035f + 0.075f * power * phase)
                val x = step * (index + 1)
                val y = h / 2f + (phase - 0.5f) * power * h * 0.55f
                canvas.drawCircle(x, y, radius.coerceAtLeast(w * 0.03f), paint)
            }
        }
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
        private const val ACTION_WAKE = "com.rose.assistant.island.action.WAKE"

        @Volatile private var running = false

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

        /**
         * Слово «Роуз»: разбудить пилюлю и слушать, не открывая приложение.
         * false значит островок поднять нельзя, и зовущий сам решит, что делать.
         */
        fun wake(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            val intent = Intent(context, IslandService::class.java).setAction(ACTION_WAKE)
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (t: Throwable) {
                com.rose.assistant.CrashLog.write("island", "wake failed: $t")
                false
            }
        }

        fun isRunning(): Boolean = running

        fun stop(context: Context) {
            context.stopService(Intent(context, IslandService::class.java))
        }
    }
}
