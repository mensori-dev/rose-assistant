package com.rose.assistant.ui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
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
import com.rose.assistant.voice.Voice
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
 * Островок Rose поверх других приложений.
 *
 * 08.12 переписан на морф в духе Dynamic Island: свёрнутая пилюля и раскрытая
 * панель это один и тот же Window, который вырастает из дырки камеры при
 * раскрытии и складывается обратно при закрытии. Размеры и позиции ведёт
 * пружина (SpringKit), содержимое проявляется лесенкой, стоп молчит.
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
    private var bars: VoiceBarsView? = null
    private var dots: ThinkingDotsView? = null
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
    private var morphing = false
    private var inForeground = false
    private var settings = RoseSettings()
    private var state: UiState? = null
    private var lastNotification = ""
    private var lastMessageId = -1L
    private var userScrolledUp = false
    private var roamPausedUntil = 0L
    private var lastRoamKey = ""
    private var lastPillHeight = 0
    private var lastPillWidth = 0
    /** Один раз пересадили пилюлю по настоящему вырезу камеры. */
    private var cutoutApplied = false
    private var stopShown = false
    private var chatRows = 0
    private var roamAnim: SpringAnim? = null
    private var openAnim: SpringAnim? = null
    /** Какое состояние фокуса у окна сейчас: меняется только пересозданием. */
    private var windowFocusable = false

    private val rose: RoseViewModel
        get() = (application as RoseApplication).rose

    override fun onCreate() {
        super.onCreate()
        running = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        settings = SettingsStore(this).load()
        // Голос грузим заранее: первый ответ не должен ждать диск.
        runCatching { Voice.preload(this, settings) }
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
        popPill(pulse = true)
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
        // Вырез приходит в инсетах уже после добавления окна. Пока его нет,
        // капсула стоит по статус-бару; как только Android отдал форму
        // камеры, один раз пересобираем пилюлю и сажаем вырез внутрь.
        container.setOnApplyWindowInsetsListener { _, insets ->
            val hasCutout = insets.displayCutout?.boundingRects?.isNotEmpty() == true
            if (hasCutout && !cutoutApplied) {
                cutoutApplied = true
                container.post {
                    lastPillWidth = 0
                    lastPillHeight = 0
                    build()
                }
            } else {
                container.post { applyPosition() }
            }
            insets
        }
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
        container.background = ColorDrawable(Color.TRANSPARENT)
        container.setOnClickListener(null)
        container.setOnKeyListener(null)
        container.isFocusableInTouchMode = false
        container.clearFocus()
        avatar = null
        mascotView = null
        statusView = null
        stopView = null
        bars = null
        dots = null
        progressView = null
        stepView = null
        progressRow = null
        chatList = null
        scroll = null
        input = null
        panelView = null
        stopShown = false
        chatRows = 0

        if (expanded) buildExpanded(container) else buildCollapsed(container)
        updateWindow()
        state?.let { runCatching { applyState(it) } }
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

    /** Ширина свёрнутой пилюли: компактная капсула, плюс подкрутка «шире/уже». */
    private fun collapsedWidth(): Int {
        val base = (dp(178) + dp(settings.islandWidthExtra)).coerceIn(dp(140), panelWidth())
        val box = cutoutRect() ?: return base
        // Капсула не уже выреза: иначе дырка камеры торчит по бокам.
        return maxOf(base, box.width() + dp(96))
    }

    /** Отступ от выреза до кромки капсулы: чёрное должно его обнять. */
    private val capsulePad: Int get() = dp(3)

    /**
     * Верх капсулы на камере. Вырез должен оказаться ВНУТРИ неё, как у
     * Dynamic Island, а не висеть над пилюлей.
     */
    private fun capsuleTop(): Int {
        val box = cutoutRect() ?: return statusBarHeight()
        return (box.top - capsulePad).coerceAtLeast(0)
    }

    /**
     * Вертикальные поля пилюли: одинаковые сверху и снизу, поэтому строка
     * ровно по центру капсулы, а вырез утопает в чёрном.
     */
    private fun capsuleVerticalPadding(): Int {
        val box = cutoutRect() ?: return dp(4)
        val needed = ((box.height() - mascotSize()) / 2f).toInt() + dp(2)
        return needed.coerceIn(dp(4), dp(14))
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
        val width = collapsedWidth()
        container.setBackgroundColor(Color.TRANSPARENT)
        container.setOnClickListener(null)
        container.isFocusableInTouchMode = false
        container.clearFocus()

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(pillColor(), 26f, pillStroke())
            val padV = capsuleVerticalPadding()
            setPadding(dp(8), padV, dp(8), padV)
            layoutParams = FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            setOnClickListener { onPillTap() }
        }
        panelView = panel

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        panel.addView(row)
        row.addView(makeMascot())

        val wave = VoiceBarsView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(18)).apply {
                marginStart = dp(6)
            }
            visibility = View.GONE
        }
        bars = wave
        row.addView(wave)

        val thinking = ThinkingDotsView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(18)).apply {
                marginStart = dp(6)
            }
            visibility = View.GONE
        }
        dots = thinking
        row.addView(thinking)

        val text = label("На связи", size = if (settings.islandSize == 0) 11f else 12f).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(7), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        statusView = text
        row.addView(text)

        // Стоп как на отбойнике звонка: круглая алая кнопка, которая
        // появляется пружиной и не исчезает, пока Rose занята.
        val stop = TextView(this).apply {
            this.text = "■"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(0xFFFFE9EE.toInt())
            gravity = Gravity.CENTER
            background = rounded(0xFF9E1230.toInt(), 18f, 0xFFE24A64.toInt())
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                marginStart = dp(6)
            }
            visibility = View.GONE
            setOnClickListener { rose.requestStop() }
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
        container.post {
            lastPillWidth = container.width.coerceAtLeast(1)
            lastPillHeight = container.height.coerceAtLeast(1)
            applyPosition()
        }
    }

    /** Свёрнутая пилюля выезжает из камеры пружиной, без «пружинки на глаз». */
    private fun popCollapsed(panel: View) {
        panel.animate().cancel()
        if (!settings.islandAnimate) {
            panel.alpha = 1f
            panel.scaleX = 1f
            panel.scaleY = 1f
            panel.translationY = 0f
            return
        }
        panel.alpha = 0f
        panel.scaleX = 0.7f
        panel.scaleY = 0.7f
        panel.translationY = -dp(10).toFloat()
        SpringAnim(
            spring = Spring(stiffness = 260f, damping = 0.72f),
            durationScale = 0.8f,
        ) { p ->
            panel.alpha = p.coerceIn(0f, 1f)
            panel.scaleX = lerp(0.7f, 1f, p)
            panel.scaleY = lerp(0.7f, 1f, p)
            panel.translationY = lerp(-dp(10).toFloat(), 0f, p)
        }.start()
    }

    /** Короткий пульс, когда слово «Роуз» услышано. */
    private fun popPill(pulse: Boolean = false) {
        if (expanded) return
        val panel = panelView ?: return
        if (!settings.islandAnimate) return
        val from = if (pulse) 0.72f else 0.9f
        panel.animate().cancel()
        SpringAnim(
            spring = Spring(stiffness = 340f, damping = 0.55f),
            durationScale = 0.65f,
        ) { p ->
            val scale = lerp(from, 1f, p)
            panel.scaleX = scale
            panel.scaleY = scale
        }.start()
    }

    /** Тап по пилюле: пока говорит — молчать, в остальное время — открыть чат. */
    private fun onPillTap() {
        if (rose.status == RoseStatus.SPEAKING) {
            rose.requestStop()
            return
        }
        openChat()
    }

    private fun buildExpanded(container: FrameLayout) {
        userScrolledUp = false
        lastMessageId = -1L
        chatRows = 0
        val dim = ColorDrawable(Color.BLACK).apply { alpha = 0 }
        container.background = dim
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
        // На камере раскрытая панель это чёрная шторка от кромки экрана:
        // верхние углы прямые, содержимое начинается ниже выреза.
        val box = if (settings.islandCameraHome) cutoutRect() else null
        val panelTop = if (box != null) 0 else pillScreenRect().top.toInt().coerceIn(0, dp(140))
        val padTop = if (box != null) box.bottom + dp(8) else dp(10)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = if (box != null) {
                roundedTopless(panelColor(), 22f, 0xFF5A1A28.toInt())
            } else {
                rounded(panelColor(), 22f, 0xFF5A1A28.toInt())
            }
            setPadding(dp(12), padTop, dp(12), dp(10))
            layoutParams = FrameLayout.LayoutParams(
                width,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                topMargin = panelTop
            }
            setOnClickListener { }
        }
        container.addView(panel)
        panelView = panel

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
            TextView(this).apply {
                text = "■"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(0xFFFFE9EE.toInt())
                gravity = Gravity.CENTER
                background = rounded(0xFF9E1230.toInt(), 18f, 0xFFE24A64.toInt())
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                    marginEnd = dp(4)
                }
                visibility = View.GONE
                setOnClickListener { rose.requestStop() }
            }.also { stopView = it },
        )
        header.addView(label("×", 22f, 0xFFC9B2B8.toInt()).apply {
            setPadding(dp(8), 0, dp(2), dp(6))
            setOnClickListener { closeChat() }
        })
        panel.addView(header)

        val scroller = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(46),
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
        panel.post { fitChatHeight() }
    }

    /**
     * Раскрытие: окно становится полноэкранным, а панель стартует ровно на
     * месте пилюли и пружиной дорастает до своего места. Так остров «растёт
     * из камеры», а не подменяется другой картинкой.
     */
    private fun openChat() {
        if (expanded || morphing) return
        val from = pillScreenRect()
        expanded = true
        hideJob?.cancel()
        roamJob?.cancel()
        roamAnim?.cancel()
        build()
        val panel = panelView ?: return
        if (!settings.islandAnimate) {
            (root?.background as? ColorDrawable)?.alpha = DIM_ALPHA
            revealAll(panel)
            return
        }
        morphing = true
        com.rose.assistant.CrashLog.write("island", "open start")
        panel.postDelayed({
            val targetLeft = panel.left.toFloat()
            val targetTop = panel.top.toFloat()
            val targetW = panel.width.coerceAtLeast(1).toFloat()
            val targetH = panel.height.coerceAtLeast(1).toFloat()
            val startScaleX = from.width() / targetW
            val startScaleY = from.height() / targetH
            val shiftX = from.left - targetLeft
            val shiftY = from.top - targetTop
            panel.pivotX = 0f
            panel.pivotY = 0f
            cellChildren(panel).forEach { it.alpha = 0f }
            val dim = root?.background as? ColorDrawable
            var revealed = false

            // Доводим морф до конца, даже если кадр потерялся: окно могли
            // пересоздать, и Choreographer не всегда продолжает серию.
            fun settleOpen() {
                if (!morphing) return
                morphing = false
                if (!revealed) {
                    revealed = true
                    revealAll(panel)
                }
                panel.scaleX = 1f
                panel.scaleY = 1f
                panel.translationX = 0f
                panel.translationY = 0f
                dim?.alpha = DIM_ALPHA
                com.rose.assistant.CrashLog.write("island", "open end")
            }

            openAnim?.cancel()
            openAnim = SpringAnim(
                spring = Spring(stiffness = 210f, damping = 0.86f),
                durationScale = 1.05f,
                onFrame = { p ->
                    panel.scaleX = lerp(startScaleX, 1f, p)
                    panel.scaleY = lerp(startScaleY, 1f, p)
                    panel.translationX = lerp(shiftX, 0f, p)
                    panel.translationY = lerp(shiftY, 0f, p)
                    dim?.alpha = (DIM_ALPHA * p.coerceIn(0f, 1f)).toInt()
                    if (!revealed && p > 0.72f) {
                        revealed = true
                        revealAll(panel)
                    }
                },
                onEnd = { settleOpen() },
            )
            openAnim?.start()
            panel.postDelayed({ settleOpen() }, 1200)
        }, 16)
    }

    private fun closeChat() {
        if (!expanded || morphing) return
        input?.clearFocus()
        runCatching {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(root?.windowToken, 0)
        }
        val panel = panelView ?: return finishClose()
        if (!settings.islandAnimate) return finishClose()

        val to = pillScreenRect()
        val targetLeft = panel.left.toFloat()
        val targetTop = panel.top.toFloat()
        val targetW = panel.width.coerceAtLeast(1).toFloat()
        val targetH = panel.height.coerceAtLeast(1).toFloat()
        val endScaleX = to.width() / targetW
        val endScaleY = to.height() / targetH
        val endShiftX = to.left - targetLeft
        val endShiftY = to.top - targetTop
        val dim = root?.background as? ColorDrawable

        morphing = true
        com.rose.assistant.CrashLog.write("island", "close start")
        cellChildren(panel).forEach {
            it.animate().alpha(0f).setDuration(110).start()
        }

        // Тот же сторож: если кадры оборвутся, панель всё равно свернётся.
        fun settleClose() {
            if (!morphing) return
            com.rose.assistant.CrashLog.write("island", "close end")
            finishClose()
        }

        openAnim?.cancel()
        openAnim = SpringAnim(
            spring = Spring(stiffness = 320f, damping = 0.95f),
            durationScale = 0.9f,
            onFrame = { p ->
                panel.scaleX = lerp(1f, endScaleX, p)
                panel.scaleY = lerp(1f, endScaleY, p)
                panel.translationX = lerp(0f, endShiftX, p)
                panel.translationY = lerp(0f, endShiftY, p)
                dim?.alpha = (DIM_ALPHA * (1f - p.coerceIn(0f, 1f))).toInt()
            },
            onEnd = { settleClose() },
        )
        openAnim?.start()
        panel.postDelayed({ settleClose() }, 1000)
    }

    private fun finishClose() {
        morphing = false
        expanded = false
        build()
        scheduleAutoHide()
    }

    private fun cellChildren(view: ViewGroup): List<View> {
        val out = ArrayList<View>(view.childCount)
        for (index in 0 until view.childCount) out += view.getChildAt(index)
        return out
    }

    /** Содержимое панели проявляется лесенкой, а не появляется всё сразу. */
    private fun revealAll(panel: ViewGroup) {
        val kids = cellChildren(panel)
        if (!settings.islandAnimate) {
            kids.forEach { it.alpha = 1f }
            return
        }
        kids.forEachIndexed { index, child ->
            child.animate().cancel()
            child.alpha = 0f
            child.translationY = dp(10).toFloat()
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(45L * index)
                .setDuration(240)
                .start()
        }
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
            // Дом — дырка фронтальной камеры: капсула накрывает вырез, и он
            // утопает в чёрном, как у Dynamic Island. Центр берём у системы,
            // поэтому на Pixel 6a она садится ровно на пунш.
            lp.x = ((cutoutRect()?.centerX() ?: (screenWidth() / 2)) - width / 2 + trimX)
                .coerceIn(0, maxX)
            lp.y = (capsuleTop() + trimY)
                .coerceIn(0, (screenHeight() - height).coerceAtLeast(0))
        } else {
            lp.x = (screenWidth() * settings.islandX - width / 2f + trimX)
                .toInt().coerceIn(0, maxX)
            lp.y = (screenHeight() * settings.islandY + trimY)
                .toInt().coerceIn(0, (screenHeight() - height).coerceAtLeast(0))
        }
        runCatching { windowManager.updateViewLayout(view, lp) }
    }

    /** Где сейчас пилюля, в экранных координатах. Нужно морфу и закрытию. */
    private fun pillScreenRect(): RectF {
        val width = lastPillWidth.takeIf { it > 0 } ?: collapsedWidth()
        val height = (lastPillHeight.takeIf { it > 0 } ?: dp(38))
        val maxX = (screenWidth() - width).coerceAtLeast(0)
        val trimX = dp(settings.islandTrimX)
        val trimY = dp(settings.islandTrimY)
        val left: Int
        val top: Int
        if (settings.islandCameraHome) {
            left = ((cutoutRect()?.centerX() ?: (screenWidth() / 2)) - width / 2 + trimX)
                .coerceIn(0, maxX)
            top = (capsuleTop() + trimY)
                .coerceIn(0, (screenHeight() - height).coerceAtLeast(0))
        } else {
            left = (screenWidth() * settings.islandX - width / 2f + trimX)
                .toInt().coerceIn(0, maxX)
            top = (screenHeight() * settings.islandY + trimY)
                .toInt().coerceIn(0, (screenHeight() - height).coerceAtLeast(0))
        }
        return RectF(
            left.toFloat(),
            top.toFloat(),
            (left + width).toFloat(),
            (top + height).toFloat(),
        )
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
            if (rects.isNullOrEmpty()) return null
            val center = screenWidth() / 2
            val best = rects.minByOrNull { abs(it.centerX() - center) } ?: return null
            // Скруглённые углы дисплея Android тоже присылает как «вырезы»,
            // только их центр у самой кромки. Настоящая камера (пунш или
            // чёлка) стоит по центру, поэтому боковые «углы» игнорируем:
            // иначе капсула уезжала в угол экрана.
            if (abs(best.centerX() - center) > screenWidth() / 8) return null
            best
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
        // Флаг NOT_FOCUSABLE нельзя поменять через updateViewLayout: Android
        // читает его только при добавлении окна. Без пересоздания клавиатура
        // в мини-чате не открывалась вовсе.
        if (expanded != windowFocusable) {
            windowFocusable = expanded
            runCatching { windowManager.removeView(view) }
            runCatching { windowManager.addView(view, lp) }
        } else {
            runCatching { windowManager.updateViewLayout(view, lp) }
        }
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
                    notice = rose.notice,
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
            newState.settings.islandShowReply != settings.islandShowReply ||
            newState.settings.islandAnimate != settings.islandAnimate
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
            (panelView?.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
                lp.width = collapsedWidth()
                panelView?.layoutParams = lp
            }
            panelView?.requestLayout()
            root?.post { applyPosition() }
        }
        if (positionChanged && !expanded) {
            root?.post { applyPosition() }
        }
        panelView?.background = if (expanded) {
            if (settings.islandCameraHome && cutoutRect() != null) {
                roundedTopless(panelColor(), 22f, 0xFF5A1A28.toInt())
            } else {
                rounded(panelColor(), 22f, 0xFF5A1A28.toInt())
            }
        } else {
            rounded(pillColor(), 26f, pillStroke())
        }

        val text = if (newState.notice.isNotBlank()) newState.notice else statusText(newState)
        setStatusText(text)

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
        val speaking = newState.status == RoseStatus.SPEAKING
        val thinkingNow = newState.status == RoseStatus.THINKING

        // Эквалайзер вместо точек: 4 столбика пляшут в такт голосу.
        if (listening || speaking) {
            if (bars?.visibility != View.VISIBLE) bars?.visibility = View.VISIBLE
            bars?.setLevel(if (listening) newState.level else (0.55f + voiceLevel * 0.45f))
        } else {
            if (bars?.visibility == View.VISIBLE) {
                bars?.setLevel(0f)
                bars?.visibility = View.GONE
            }
        }
        dots?.visibility = if (thinkingNow) View.VISIBLE else View.GONE
        if (thinkingNow) dots?.setAnimate(settings.islandAnimate)

        if (listening && previous?.status != RoseStatus.LISTENING && !expanded) {
            popPill(pulse = true)
        }
        if (speaking && previous?.status != RoseStatus.SPEAKING && !expanded) {
            popPill(pulse = false)
        }
        if (!expanded) {
            val target = if (listening || speaking) {
                1f + voiceLevel.coerceIn(0f, 1f) * 0.10f
            } else {
                1f
            }
            if (abs((panelView?.scaleX ?: 1f) - target) > 0.01f) {
                panelView?.animate()
                    ?.scaleX(target)
                    ?.scaleY(target)
                    ?.setDuration(120)
                    ?.start()
            }
        }

        // Режим задачи: полоска шагов и кнопка стоп. В простое лишнего нет.
        val working = newState.taskActive
        val busy = working || newState.status != RoseStatus.IDLE || newState.notice.isNotBlank()
        setStopVisible(busy)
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

        val notifText = when {
            newState.notice.isNotBlank() -> newState.notice
            newState.status == RoseStatus.LISTENING -> "Слушаю…"
            else -> text
        }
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

    /** Смена текста не дёргает пилюлю: старый текст гаснет, новый приходит. */
    private fun setStatusText(text: String) {
        val view = statusView ?: return
        if (view.text.toString() == text) return
        view.text = text
        if (!settings.islandAnimate || expanded) return
        view.animate().cancel()
        view.alpha = 0.25f
        view.translationY = dp(3).toFloat()
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(180)
            .start()
    }

    private fun setStopVisible(show: Boolean) {
        val view = stopView ?: return
        if (show == stopShown) return
        stopShown = show
        view.animate().cancel()
        if (show) {
            view.visibility = View.VISIBLE
            if (!settings.islandAnimate) return
            view.alpha = 0f
            view.scaleX = 0.4f
            view.scaleY = 0.4f
            SpringAnim(
                spring = Spring(stiffness = 380f, damping = 0.6f),
                durationScale = 0.7f,
            ) { p ->
                view.alpha = p.coerceIn(0f, 1f)
                view.scaleX = lerp(0.4f, 1f, p)
                view.scaleY = lerp(0.4f, 1f, p)
            }.start()
        } else {
            if (!settings.islandAnimate) {
                view.visibility = View.GONE
                return
            }
            view.animate()
                .alpha(0f)
                .scaleX(0.4f)
                .scaleY(0.4f)
                .setDuration(140)
                .withEndAction {
                    if (!stopShown) {
                        view.visibility = View.GONE
                        view.alpha = 1f
                        view.scaleX = 1f
                        view.scaleY = 1f
                    }
                }
                .start()
        }
    }

    private fun statusText(state: UiState): String {
        if (!state.notice.isBlank()) return state.notice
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

    /**
     * Не перерисовываем историю целиком: доклеиваем только новые строки
     * и даём им влететь снизу. Старые пузыри не мигают.
     */
    private fun renderChat(state: UiState) {
        val list = chatList ?: return
        val messages = state.messages
        if (list.childCount > messages.size) {
            list.removeAllViews()
            chatRows = 0
        }
        for (index in chatRows until messages.size) {
            val message = messages[index]
            val row = messageRow(message)
            list.addView(row)
            if (settings.islandAnimate) {
                row.alpha = 0f
                row.translationY = dp(10).toFloat()
                row.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(200)
                    .start()
            }
        }
        chatRows = messages.size
        if (!userScrolledUp) {
            scroll?.post { scroll?.fullScroll(View.FOCUS_DOWN) }
        }
        fitChatHeight()
    }

    /** Максимальная высота истории: дальше она скроллится. */
    private fun maxChatHeight(): Int = when (settings.islandSize.coerceIn(0, 2)) {
        0 -> dp(220)
        1 -> dp(280)
        else -> dp(340)
    }

    /**
     * Высота истории по содержимому, как у шторки: два сообщения — маленькая
     * панель, длинная переписка — до предела и скролл. Растёт пружиной.
     */
    private fun fitChatHeight() {
        val list = chatList ?: return
        val scroller = scroll ?: return
        val lp = scroller.layoutParams as? LinearLayout.LayoutParams ?: return
        val padding = dp(8)
        list.post {
            val target = (list.height + padding).coerceIn(dp(46), maxChatHeight())
            if (lp.height == target) return@post
            if (!settings.islandAnimate) {
                lp.height = target
                scroller.layoutParams = lp
                return@post
            }
            val from = lp.height.coerceAtLeast(dp(30))
            SpringAnim(
                spring = Spring(stiffness = 240f, damping = 1f),
                durationScale = 0.9f,
                onFrame = { p ->
                    lp.height = (from + (target - from) * p).toInt()
                    scroller.layoutParams = lp
                },
            ).start()
        }
    }

    private fun messageRow(message: UiMessage): View {
        if (message.kind == "note") {
            return label(message.text, 9f, 0xFF7A6068.toInt()).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(3), 0, dp(3))
            }
        }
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
            if (expanded && !morphing) closeChat()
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
                if (expanded || morphing || !settings.islandRoam) continue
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
                glideTo(
                    x.coerceIn(0, (screenWidth() - width).coerceAtLeast(0)),
                    y.coerceIn(0, (screenHeight() - height).coerceAtLeast(0)),
                )
            }
        }
    }

    /** Переезд по экрану одной пружиной, а не восемнадцатью шагами по 45 мс. */
    private fun glideTo(targetX: Int, targetY: Int) {
        val view = root ?: return
        val lp = params ?: return
        if (expanded) return
        val startX = lp.x
        val startY = lp.y
        roamAnim?.cancel()
        roamAnim = SpringAnim(
            spring = Spring(stiffness = 90f, damping = 0.95f),
            durationScale = 1f,
        ) { p ->
            if (!expanded) {
                lp.x = (startX + (targetX - startX) * p).roundToInt()
                lp.y = (startY + (targetY - startY) * p).roundToInt()
                runCatching { windowManager.updateViewLayout(view, lp) }
            }
        }
        roamAnim?.start()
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
     * Свёрнутая капсула дома на камере — непрозрачный чёрный: дырка выреза
     * должна утонуть в ней, как у Dynamic Island. Полупрозрачная капсула
     * показывала бы обои вокруг камеры и «слипания» не было бы.
     * Вне камеры — обычный тёмно-винный цвет панели.
     */
    private fun pillColor(): Int {
        if (settings.islandCameraHome) return Color.BLACK
        return panelColor()
    }

    /** Обводка капсулы на камере тоже чёрная: рамка разбивала бы силуэт. */
    private fun pillStroke(): Int =
        if (settings.islandCameraHome) Color.BLACK else 0xFF5A1A28.toInt()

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

    /**
     * Прямые верхние углы и скруглённые нижние: раскрытая панель на камере
     * выглядит как шторка, спускающаяся от кромки экрана, а не как карточка.
     */
    private fun roundedTopless(color: Int, bottomRadiusDp: Float, stroke: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            val r = dp(bottomRadiusDp).toFloat()
            cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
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
        roamAnim?.cancel()
        openAnim?.cancel()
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
        val notice: String,
        val level: Float,
        val narration: String,
        val messages: List<UiMessage>,
        val settings: RoseSettings,
        val taskActive: Boolean,
        val taskStep: Int,
        val taskMax: Int,
    ) {
        val lastReply: String?
            get() = messages.lastOrNull { !it.fromUser && it.kind != "note" }?.text
    }

    /** Эквалайзер внутри пилюли: четыре столбика пляшут в такт голосу. */
    private inner class VoiceBarsView(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFF5C74.toInt()
        }
        private var target = 0f
        private val currents = FloatArray(BARS)
        private var animate = true

        fun setLevel(value: Float) {
            target = value.coerceIn(0f, 1f)
            invalidate()
        }

        fun setAnimate(value: Boolean) {
            animate = value
        }

        override fun onDraw(canvas: Canvas) {
            val h = height.toFloat()
            val w = width.toFloat()
            if (h <= 0f || w <= 0f) return
            val time = System.currentTimeMillis() / 1000f
            val slot = w / BARS
            val barWidth = slot * 0.42f
            var alive = target > 0.01f
            for (index in 0 until BARS) {
                val wave = if (animate) {
                    0.5f + 0.5f * sin(time * 7.5f + index * 1.15f)
                } else {
                    0.7f
                }
                val goal = target * (0.25f + 0.75f * wave)
                currents[index] += (goal - currents[index]) * 0.3f
                if (currents[index] > 0.01f) alive = true
                val barHeight = h * (0.16f + 0.84f * currents[index])
                val left = slot * index + (slot - barWidth) / 2f
                val top = (h - barHeight) / 2f
                paint.alpha = (120 + 135 * currents[index]).toInt().coerceIn(0, 255)
                canvas.drawRoundRect(
                    left,
                    top,
                    left + barWidth,
                    top + barHeight,
                    barWidth / 2f,
                    barWidth / 2f,
                    paint,
                )
            }
            if (alive) postInvalidateDelayed(33)
        }
    }

    /** Три точки «думаю»: дышат по очереди, как у живой собеседницы. */
    private inner class ThinkingDotsView(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE24A64.toInt()
        }
        private var animate = true

        fun setAnimate(value: Boolean) {
            animate = value
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val h = height.toFloat()
            val w = width.toFloat()
            if (h <= 0f || w <= 0f) return
            val time = System.currentTimeMillis() / 1000f
            val radius = h * 0.11f
            val slot = w / 3f
            for (index in 0 until 3) {
                val phase = if (animate) {
                    0.5f + 0.5f * sin(time * 6f - index * 0.9f)
                } else {
                    0.7f
                }
                val cy = h / 2f - (phase - 0.5f) * h * 0.35f
                paint.alpha = (90 + 165 * phase).toInt().coerceIn(0, 255)
                canvas.drawCircle(slot * (index + 0.5f), cy, radius, paint)
            }
            postInvalidateDelayed(50)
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
        private const val DIM_ALPHA = 84
        private const val BARS = 4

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
