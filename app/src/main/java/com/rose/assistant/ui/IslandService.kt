package com.rose.assistant.ui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.rose.assistant.MainActivity
import com.rose.assistant.R
import com.rose.assistant.RoseApplication
import com.rose.assistant.RoseStatus
import com.rose.assistant.RoseViewModel
import com.rose.assistant.UiMessage
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.ui.island.IslandActions
import com.rose.assistant.ui.island.IslandFrame
import com.rose.assistant.ui.island.IslandGeometry
import com.rose.assistant.ui.island.IslandHost
import com.rose.assistant.ui.island.IslandScreen
import com.rose.assistant.ui.island.IslandUi
import com.rose.assistant.ui.island.PillBox
import com.rose.assistant.ui.theme.RoseTheme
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
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Островок Rose поверх других приложений.
 *
 * 08.12 переписан на морф в духе Dynamic Island: свёрнутая пилюля и раскрытая
 * панель это один и тот же Window, который вырастает из дырки камеры при
 * раскрытии и складывается обратно при закрытии. Размеры и позиции ведёт
 * пружина (SpringKit), содержимое проявляется лесенкой, стоп молчит.
 *
 * 09.12 переписан на Compose: окно живёт в двух статических геометриях
 * (пилюля с хитбоксом и полный экран), меняется только на границе жеста,
 * а всю анимацию рисует Compose. Покадрового updateViewLayout больше нет.
 */
class IslandService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager

    private var root: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null
    private val host = IslandHost()
    private val ui = IslandUi()

    private var observer: Job? = null
    private var hideJob: Job? = null
    private var roamJob: Job? = null
    private var inForeground = false
    private var expanded = false
    private var closing = false
    private var windowFocusable = false
    private var settings = RoseSettings()
    private var cutoutCache: Rect? = null
    private var lastNotification = ""
    private var lastRoamKey = ""
    private var roamX: Int? = null
    private var roamY: Int? = null

    private val rose: RoseViewModel
        get() = (application as RoseApplication).rose

    private val actions = IslandActions(
        onOpen = { openChat() },
        onClose = { closeChat() },
        onSend = { text -> sendFromChat(text) },
        onMic = { micFromChat() },
        onStop = { rose.requestStop() },
        onClosed = { finishClose() },
    )

    override fun onCreate() {
        super.onCreate()
        running = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        settings = SettingsStore(this).load()
        ui.settings = settings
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
        ui.wakeTick += 1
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
        if (root != null) return
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        cutoutCache = cutoutFromMetrics()
        host.start()
        val view = ComposeView(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            // Окно пересоздаётся ради фокуса. Композицию надёжнее собрать
            // заново: всё состояние островка живёт в IslandUi, а не здесь,
            // поэтому пересборка не мигает и не оставляет мёртвый recomposer.
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        }
        view.setViewTreeLifecycleOwner(host)
        view.setViewTreeSavedStateRegistryOwner(host)
        view.setContent {
            RoseTheme {
                IslandScreen(ui = ui, actions = actions)
            }
        }
        view.isFocusableInTouchMode = false
        view.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP && expanded) {
                closeChat()
                true
            } else {
                false
            }
        }
        // Вырез приходит в инсетах уже после добавления окна. Как только
        // Android отдал форму камеры, один раз пересаживаем пилюлю.
        view.setOnApplyWindowInsetsListener { _, insets ->
            val fresh = IslandGeometry.pickCutout(insets.displayCutout, displayWidth())
            if (fresh != null && fresh != cutoutCache) {
                cutoutCache = fresh
                if (!expanded) view.post { refreshGeometry() }
            }
            insets
        }
        updateFrame()
        root = view
        val lp = buildParams(false)
        params = lp
        try {
            windowManager.addView(view, lp)
            windowFocusable = false
        } catch (t: Throwable) {
            com.rose.assistant.CrashLog.write("island", "add failed: $t")
            root = null
            stopSelf()
        }
    }

    // ---------------------------------------------------------------- окно

    private fun buildParams(expandedNow: Boolean): WindowManager.LayoutParams {
        val pill = pillBox()
        val hit = dp(HIT_DP)
        val flags = if (expandedNow) {
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        }
        return WindowManager.LayoutParams(
            if (expandedNow) {
                WindowManager.LayoutParams.MATCH_PARENT
            } else {
                pill.width + hit * 2
            },
            if (expandedNow) {
                WindowManager.LayoutParams.MATCH_PARENT
            } else {
                pill.height + hit * 2
            },
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            softInputMode = if (expandedNow) {
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            } else {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
            }
            x = if (expandedNow) 0 else pill.left - hit
            y = if (expandedNow) 0 else pill.top - hit
            if (Build.VERSION.SDK_INT >= 31) {
                blurBehindRadius = if (expandedNow && blurAvailable()) BLUR_RADIUS else 0
            }
        }
    }

    /**
     * Геометрия окна меняется только здесь и только по событию: открытие,
     * закрытие, смена настроек. В кадре анимации WindowManager не трогаем.
     */
    private fun applyWindow(focusable: Boolean) {
        val view = root ?: return
        val lp = buildParams(expanded)
        params = lp
        if (focusable != windowFocusable) {
            // Флаг NOT_FOCUSABLE нельзя поменять через updateViewLayout:
            // Android читает его только при добавлении окна.
            windowFocusable = focusable
            com.rose.assistant.CrashLog.write(
                "island",
                "window expanded=$expanded focus=$focusable size=${lp.width}x${lp.height} at=${lp.x},${lp.y}",
            )
            runCatching { windowManager.removeView(view) }
            runCatching { windowManager.addView(view, lp) }
        } else {
            runCatching { windowManager.updateViewLayout(view, lp) }
        }
    }

    private fun refreshGeometry() {
        updateFrame()
        if (root != null && !expanded) applyWindow(focusable = false)
    }

    private fun updateFrame() {
        val pill = pillBox()
        val cut = cutout()
        ui.frame = IslandFrame(
            pillLeft = pill.left,
            pillTop = pill.top,
            pillWidth = pill.width,
            pillHeight = pill.height,
            cutoutBottom = cut?.bottom ?: 0,
            hit = dp(HIT_DP),
            cameraHome = settings.islandCameraHome,
        )
    }

    /** Свёрнутая пилюля: ровно на вырез камеры, с запасом на чёрное. */
    private fun pillBox(): PillBox {
        val screenW = displayWidth()
        val screenH = displayHeight()
        val cut = cutout()
        val pad = dp(3)
        val height = maxOf(mascotSize() + dp(8), dp(34), (cut?.height() ?: 0) + pad * 2)
        val base = dp(168 + settings.islandWidthExtra).coerceIn(dp(128), panelWidth())
        val width = maxOf(base, (cut?.width() ?: 0) + dp(22))
        val left: Int
        val top: Int
        if (settings.islandCameraHome) {
            val centerX = cut?.centerX() ?: (screenW / 2)
            left = centerX - width / 2 + dp(settings.islandTrimX)
            val baseTop = if (cut != null) cut.top - pad else statusBarHeight() + dp(4)
            top = baseTop + dp(settings.islandTrimY)
        } else if (roamX != null && roamY != null) {
            left = roamX ?: 0
            top = roamY ?: 0
        } else {
            left = (screenW * settings.islandX - width / 2f + dp(settings.islandTrimX)).toInt()
            top = (screenH * settings.islandY + dp(settings.islandTrimY)).toInt()
        }
        return PillBox(
            left = left.coerceIn(0, (screenW - width).coerceAtLeast(0)),
            top = top.coerceIn(0, (screenH - height).coerceAtLeast(0)),
            width = width,
            height = height,
        )
    }

    private fun cutout(): Rect? {
        cutoutCache?.let { return it }
        val fresh = cutoutFromMetrics() ?: cutoutFromInsets()
        if (fresh != null) cutoutCache = fresh
        return fresh
    }

    private fun cutoutFromMetrics(): Rect? = runCatching {
        IslandGeometry.pickCutout(
            windowManager.currentWindowMetrics.windowInsets.displayCutout,
            displayWidth(),
        )
    }.getOrNull()

    private fun cutoutFromInsets(): Rect? = runCatching {
        IslandGeometry.pickCutout(root?.rootWindowInsets?.displayCutout, displayWidth())
    }.getOrNull()

    private fun blurAvailable(): Boolean =
        Build.VERSION.SDK_INT >= 31 &&
            runCatching { windowManager.isCrossWindowBlurEnabled }.getOrDefault(false)

    // ------------------------------------------------------------- открытие

    private fun openChat() {
        if (expanded || closing) return
        com.rose.assistant.CrashLog.write("island", "open")
        expanded = true
        closing = false
        hideJob?.cancel()
        roamJob?.cancel()
        roamX = null
        roamY = null
        updateFrame()
        // Сначала состояние, потом окно: новая композиция сразу соберётся
        // раскрытой и стартует морф из камеры, без кадра «пилюли на весь экран».
        ui.closeRequested = false
        ui.typing = false
        ui.inputFocused = false
        ui.open = true
        applyWindow(focusable = true)
        root?.isFocusableInTouchMode = true
        root?.requestFocus()
    }

    private fun closeChat() {
        if (!expanded || closing) return
        com.rose.assistant.CrashLog.write("island", "close asked")
        hideKeyboard()
        if (!settings.islandAnimate) {
            finishClose()
            return
        }
        closing = true
        ui.closeRequested = true
    }

    /**
     * Вызывается Compose строго после пружины закрытия: карточка уже сложилась
     * в пилюлю, поэтому окно можно безопасно сжать до её размера.
     */
    private fun finishClose() {
        if (!expanded) return
        com.rose.assistant.CrashLog.write("island", "finish close")
        expanded = false
        closing = false
        ui.open = false
        ui.closeRequested = false
        ui.typing = false
        ui.inputFocused = false
        root?.isFocusableInTouchMode = false
        root?.clearFocus()
        updateFrame()
        applyWindow(focusable = false)
        setupRoam()
    }

    private fun sendFromChat(text: String): Boolean {
        val clean = text.trim()
        if (clean.isBlank()) return false
        if (rose.status == RoseStatus.THINKING) return false
        hiddenKeyboardSoon()
        rose.onSendText(clean)
        return true
    }

    private fun micFromChat() {
        closeChat()
        rose.onIslandMic()
    }

    private fun hideKeyboard() {
        runCatching {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(root?.windowToken, 0)
        }
    }

    private fun hiddenKeyboardSoon() {
        root?.postDelayed({ hideKeyboard() }, 120)
    }

    // --------------------------------------------------------------- состояние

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

    private fun applyState(next: UiState) {
        val old = settings
        settings = next.settings
        val geometryChanged = old.islandCameraHome != settings.islandCameraHome ||
            old.islandTrimX != settings.islandTrimX ||
            old.islandTrimY != settings.islandTrimY ||
            old.islandWidthExtra != settings.islandWidthExtra ||
            old.islandSize != settings.islandSize ||
            old.islandStyle != settings.islandStyle
        if (!expanded && geometryChanged) {
            roamX = null
            roamY = null
            refreshGeometry()
        }
        ui.settings = settings
        ui.status = next.status
        ui.partial = next.partial
        ui.notice = next.notice
        ui.level = next.level
        ui.narration = next.narration
        ui.messages = next.messages
        ui.taskActive = next.taskActive
        ui.taskStep = next.taskStep
        ui.taskMax = next.taskMax
        ui.emotion = emotionFor(next)
        ui.pillText = if (next.notice.isNotBlank()) next.notice else statusText(next)
        // Пилюля дышит в такт голосу: и когда слушает, и когда говорит.
        ui.voiceLevel = when (next.status) {
            RoseStatus.LISTENING -> next.level
            RoseStatus.SPEAKING -> 0.5f + next.level * 0.5f
            else -> 0f
        }
        val notifText = when {
            next.notice.isNotBlank() -> next.notice
            next.status == RoseStatus.LISTENING -> "Слушаю…"
            else -> statusText(next)
        }
        updateNotification(notifText)
        if (expanded && next.status == RoseStatus.IDLE && !next.lastReply.isNullOrBlank()) {
            scheduleAutoHide()
        } else {
            hideJob?.cancel()
        }
        val roamKey = "${settings.islandRoam}|${settings.islandStyle}|" +
            "${settings.islandCameraHome}|$expanded"
        if (roamKey != lastRoamKey) {
            lastRoamKey = roamKey
            setupRoam()
        }
    }

    private fun scheduleAutoHide() {
        if (settings.islandAutoHide <= 0) {
            hideJob?.cancel()
            return
        }
        hideJob?.cancel()
        hideJob = scope.launch {
            delay(settings.islandAutoHide * 1000L)
            if (ui.inputFocused || ui.typing) return@launch
            if (expanded && !closing) closeChat()
        }
    }

    // ------------------------------------------------------------------ прогулки

    private fun setupRoam() {
        roamJob?.cancel()
        if (!settings.islandRoam || settings.islandCameraHome || expanded) return
        roamJob = scope.launch {
            while (isActive) {
                delay(Random.nextLong(20_000L, 40_000L))
                if (expanded || closing || !settings.islandRoam || settings.islandCameraHome) continue
                if (rose.status != RoseStatus.IDLE) continue
                val view = root ?: continue
                val pill = pillBox()
                val maxX = (displayWidth() - pill.width).coerceAtLeast(0)
                val maxY = (displayHeight() - pill.height).coerceAtLeast(0)
                roamX = if (Random.nextBoolean()) dp(12) else (maxX - dp(12)).coerceAtLeast(0)
                roamY = if (Random.nextBoolean()) dp(44) else (maxY - dp(90)).coerceAtLeast(dp(44))
                // Один дискретный переезд с растворением, без WindowManager в кадре.
                view.animate().cancel()
                view.animate().alpha(0f).setDuration(140).withEndAction {
                    updateFrame()
                    applyWindow(focusable = false)
                    view.animate().alpha(1f).setDuration(200).start()
                }.start()
            }
        }
    }

    // ---------------------------------------------------------------- мелочи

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

    private fun statusText(next: UiState): String {
        if (next.notice.isNotBlank()) return next.notice
        if (next.status == RoseStatus.SPEAKING && next.narration.isNotBlank()) {
            return next.narration
        }
        if (!next.banner.isNullOrBlank()) return next.banner
        return when (next.status) {
            RoseStatus.LISTENING ->
                if (next.partial.isBlank()) "Слушаю…" else next.partial
            RoseStatus.THINKING -> "Думаю…"
            RoseStatus.SPEAKING ->
                next.narration.ifBlank {
                    if (settings.islandShowReply) {
                        next.lastReply.orEmpty().ifBlank { "Говорю…" }
                    } else {
                        "Говорю…"
                    }
                }
            RoseStatus.IDLE ->
                if (settings.islandShowReply) {
                    next.lastReply.orEmpty().ifBlank { "На связи" }
                } else {
                    "На связи"
                }
        }
    }

    private fun emotionFor(next: UiState): AvatarEmotion = when (next.status) {
        RoseStatus.LISTENING -> AvatarEmotion.LISTENING
        RoseStatus.THINKING -> AvatarEmotion.THINKING
        RoseStatus.SPEAKING -> AvatarEmotion.TALKING
        else -> RoseFace.emotionOf(next.lastReply.orEmpty())
    }

    private fun mascotSize(): Int = when (settings.islandSize.coerceIn(0, 2)) {
        0 -> dp(24)
        1 -> dp(30)
        else -> dp(38)
    }

    private fun panelWidth(): Int = when (settings.islandSize.coerceIn(0, 2)) {
        0 -> dp(292)
        1 -> dp(330)
        else -> dp(372)
    }

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(28)
    }

    private fun displayWidth(): Int = resources.displayMetrics.widthPixels
    private fun displayHeight(): Int = resources.displayMetrics.heightPixels

    private fun dp(value: Int): Int = dp(value.toFloat())
    private fun dp(value: Float): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value,
        resources.displayMetrics,
    ).roundToInt()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        cutoutCache = null
        root?.post {
            updateFrame()
            if (!expanded) applyWindow(focusable = false)
        }
    }

    override fun onDestroy() {
        running = false
        inForeground = false
        observer?.cancel()
        roamJob?.cancel()
        hideJob?.cancel()
        scope.cancel()
        host.stop()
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

    companion object {
        private const val CHANNEL = "rose_island"
        private const val NOTIFICATION_ID = 7321
        private const val ACTION_WAKE = "com.rose.assistant.island.action.WAKE"
        private const val HIT_DP = 14
        private const val BLUR_RADIUS = 26

        @Volatile private var running = false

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
