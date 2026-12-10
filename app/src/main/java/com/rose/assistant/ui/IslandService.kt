package com.rose.assistant.ui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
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
import com.rose.assistant.automation.RoseEyes
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.memory.StoryThreadStore
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.data.reminders.ReminderStore
import com.rose.assistant.ui.island.AmbientNudge
import com.rose.assistant.ui.island.IslandActions
import com.rose.assistant.ui.island.IslandBehaviorController
import com.rose.assistant.ui.island.IslandCopy
import com.rose.assistant.ui.island.IslandFrame
import com.rose.assistant.ui.island.IslandGeometry
import com.rose.assistant.ui.island.IslandHost
import com.rose.assistant.ui.island.IslandNudgeQueue
import com.rose.assistant.ui.island.IslandScreen
import com.rose.assistant.ui.island.IslandSpec
import com.rose.assistant.ui.island.IslandUi
import com.rose.assistant.ui.island.PillBox
import com.rose.assistant.ui.island.WindowGeom
import com.rose.assistant.ui.theme.RoseTheme
import com.rose.assistant.voice.Voice
import com.rose.assistant.wake.WakeBootstrap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
 * 09.12 переписан на Compose: окно живёт в статических геометриях и меняется
 * только на границе события, а всю анимацию рисует Compose. Вечером 09.12
 * геометрий стало три: пилюля в покое (чёрная капсула ровно по камере),
 * активный остров (слушает/думает/говорит, 280×76) и полный экран для
 * мини-чата (компактный верхний виджет). Послесвечение ответа ~3 секунды.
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
    private var lingerJob: Job? = null
    private var ambientJob: Job? = null
    private var thinkJob: Job? = null
    private var thinkStartedAt = 0L
    private var nudgeShowJob: Job? = null
    private lateinit var behavior: IslandBehaviorController
    private val nudges = IslandNudgeQueue()
    private val reminders by lazy { ReminderStore(this) }
    private val threads by lazy { StoryThreadStore(this) }
    private var inForeground = false
    private var expanded = false
    private var closing = false
    private var activeWindow = false
    private var lastStatus = RoseStatus.IDLE
    private var windowFocusable = false
    private var settings = RoseSettings()
    private var cutoutCache: Rect? = null
    private var lastNotification = ""
    private var lastRoamKey = ""
    private var roamX: Int? = null
    private var roamY: Int? = null

    private val rose: RoseViewModel
        get() = (application as RoseApplication).rose

    /**
     * Экран включили или разблокировали: удобный момент вернуть слух, если
     * после перезагрузки система его срезала. Регистрируется вручную, потому
     * что ACTION_SCREEN_ON нельзя объявить в манифесте.
     */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT,
                -> WakeBootstrap.onScreenOn(this@IslandService)
            }
        }
    }

    private val actions = IslandActions(
        onOpen = { openChat() },
        onClose = { closeChat() },
        onOpenApp = { openApp() },
        onListen = { rose.onIslandMic() },
        onTouch = { touchIsland() },
        onSettled = { settleCompact() },
        onSend = { text -> sendFromChat(text) },
        onMic = { micFromChat() },
        onStop = { rose.requestStop() },
        onClosed = { finishClose() },
    )

    override fun onCreate() {
        super.onCreate()
        running = true
        com.rose.assistant.CrashLog.write("island", "service start build=$BUILD_TAG")
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        settings = SettingsStore(this).load()
        ui.settings = settings
        behavior = IslandBehaviorController(this)
        behavior.update(settings.islandAmbient, settings.islandNudges)
        ui.behavior = behavior.refresh()
        // Голос грузим заранее: первый ответ не должен ждать диск.
        runCatching { Voice.preload(this, settings) }
        // Слух после перезагрузки возвращаем на включении и разблокировке экрана.
        runCatching {
            ContextCompat.registerReceiver(
                this,
                screenReceiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_USER_PRESENT)
                },
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!startForegroundCompat()) return START_NOT_STICKY
        if (root == null) addOverlay()
        observe()
        startAmbient()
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
        val lp = buildParams()
        params = lp
        try {
            windowManager.addView(view, lp)
            windowFocusable = false
            com.rose.assistant.CrashLog.write(
                "island",
                "window add ok size=${lp.width}x${lp.height} at=${lp.x},${lp.y}" +
                    " gravity=${lp.gravity} screen=${displayWidth()}x${displayHeight()}" +
                    " cutout=${cutoutCache?.let { "${it.left},${it.top},${it.width()},${it.height()}" }}",
            )
            // Что система реально сделала с окном, а не что мы попросили.
            view.post {
                com.rose.assistant.CrashLog.write(
                    "island",
                    "window laid x=${view.x} y=${view.y} w=${view.width} h=${view.height}",
                )
                // Видимое окно это новая ступень для запуска слуха. Первый
                // кадр система может ещё не считать видимым, поэтому пробуем
                // сразу и ещё раз через секунду.
                WakeBootstrap.onIslandVisible(this)
                view.postDelayed({ WakeBootstrap.onIslandVisible(this) }, 1_200L)
            }
            captureAnchor(view)
        } catch (t: Throwable) {
            com.rose.assistant.CrashLog.write("island", "add failed: $t")
            root = null
            stopSelf()
        }
    }

    // ---------------------------------------------------------------- окно

    /**
     * Геометрия окна в пикселях. Дома никакой математики с вырезом: Android
     * сам ставит оверлей на безопасную верхнюю границу под статус-баром,
     * поэтому x = trim, y = 0, а горизонталь держит CENTER_HORIZONTAL.
     * Размеры окон подобраны так, чтобы капсула всегда была в центре:
     * 5dp запаса сверху и снизу в обоих состояниях.
     */
    private fun windowBox(): WindowGeom {
        if (expanded) {
            return WindowGeom(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                0,
                0,
            )
        }
        val hit = dp(IslandSpec.roamHit.value)
        if (!settings.islandCameraHome) {
            val box = if (activeWindow) activeBox(pillBox()) else pillBox()
            return WindowGeom(box.width + hit * 2, box.height + hit * 2, box.left - hit, box.top - hit)
        }
        val pill = settings.islandPillWidth.coerceIn(80, 160)
        val width = if (activeWindow) {
            dp(IslandSpec.activeWindowWidth.value)
        } else {
            dp(pill + 24)
        }
        val height = dp(
            if (activeWindow) IslandSpec.activeWindowHeight.value
            else IslandSpec.restWindowHeight.value,
        )
        return WindowGeom(width, height, dp(settings.islandTrimX), dp(settings.islandTrimY).coerceAtLeast(0))
    }

    private fun buildParams(): WindowManager.LayoutParams {
        val expandedNow = expanded
        val win = windowBox()
        val flags = if (expandedNow) {
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }
        val lp = WindowManager.LayoutParams(
            win.width,
            win.height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        )
        lp.apply {
            // Дома окно стоит по центру горизонтали, x это только trim-сдвиг.
            // Android сам выбирает безопасный верх под статус-баром, поэтому
            // y = 0 и никакой драки с вырезом камеры.
            gravity = if (!expandedNow && settings.islandCameraHome) {
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            } else {
                Gravity.TOP or Gravity.START
            }
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            softInputMode = if (expandedNow) {
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            } else {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
            }
            x = win.x
            y = win.y
        }
        return lp
    }

    /**
     * Геометрия окна меняется только здесь и только по событию: открытие,
     * закрытие, смена настроек. В кадре анимации WindowManager не трогаем.
     * Ошибку add/update больше не глотаем молча: пишем в лог с размерами,
     * иначе окно тихо остаётся в старой рамке и режет Compose.
     */
    private fun applyWindow(focusable: Boolean) {
        val view = root ?: return
        val lp = buildParams()
        params = lp
        val regrant = focusable != windowFocusable
        if (regrant) {
            // Флаг NOT_FOCUSABLE нельзя поменять через updateViewLayout:
            // Android читает его только при добавлении окна.
            windowFocusable = focusable
        }
        val result = runCatching {
            if (regrant) {
                windowManager.removeView(view)
                windowManager.addView(view, lp)
            } else {
                windowManager.updateViewLayout(view, lp)
            }
        }
        com.rose.assistant.CrashLog.write(
            "island",
            "window ${if (regrant) "re-add" else "update"} ok=${result.isSuccess}" +
                " expanded=$expanded focus=$focusable size=${lp.width}x${lp.height}" +
                " at=${lp.x},${lp.y} gravity=${lp.gravity}" +
                (result.exceptionOrNull()?.let { " err=$it" } ?: ""),
        )
        if (!expanded) captureAnchor(view)
    }

    /**
     * Якорь морфа: реальный центр пилюли на экране. Берём его у самого окна
     * после раскладки, поэтому trimX/trimY и то, куда система поставила
     * оверлей, учтены без догадок. Раскрытие и закрытие сходятся в одну точку.
     */
    private fun captureAnchor(view: View) {
        view.post {
            if (expanded) return@post
            if (view.width <= 0 || view.height <= 0) return@post
            val loc = IntArray(2)
            view.getLocationOnScreen(loc)
            val top = loc[1] + dp(IslandSpec.capsuleTop.value)
            val cx = loc[0] + view.width / 2
            if (cx != ui.anchorX || top != ui.anchorY) {
                ui.anchorX = cx
                ui.anchorY = top
                com.rose.assistant.CrashLog.write("island", "anchor $cx,$top window=${loc[0]},${loc[1]}")
            }
        }
    }

    private fun refreshGeometry() {
        updateFrame()
        if (root != null && !expanded) applyWindow(focusable = false)
    }

    private fun updateFrame() {
        val pill = pillBox()
        val act = activeBox(pill)
        val cut = cutout()
        val hit = dp(IslandSpec.roamHit.value)
        val home = settings.islandCameraHome
        // Окно и капсула считаются одной и той же windowBox: winLeft/winTop
        // это ровно lp.x/lp.y, поэтому локальные координаты Compose не могут
        // уехать за границу окна и обрезаться.
        val win = windowBox()
        ui.frame = IslandFrame(
            pillLeft = pill.left,
            pillTop = pill.top,
            pillWidth = pill.width,
            pillHeight = pill.height,
            activeLeft = act.left,
            activeTop = act.top,
            activeWidth = act.width,
            activeHeight = act.height,
            cutoutTop = cut?.top ?: 0,
            cutoutBottom = cut?.bottom ?: 0,
            statusBarTop = statusBarHeight(),
            winLeft = win.x,
            winTop = win.y,
            hit = hit,
            cameraHome = home,
        )
    }

    /**
     * Свёрнутая пилюля: капсула 108×34dp ровно на камере. Дома её центр
     * совпадает с центром выреза по обеим осям, а не прижимается к кромке.
     */
    private fun pillBox(): PillBox {
        val screenW = displayWidth()
        val screenH = displayHeight()
        val cut = cutout()
        val width = dp(IslandSpec.pillWidth.value)
        val height = dp(IslandSpec.pillHeight.value)
        val left: Int
        val top: Int
        if (settings.islandCameraHome) {
            val centerX = cut?.centerX() ?: (screenW / 2)
            val centerY = cut?.centerY() ?: (statusBarHeight() + dp(12))
            left = centerX - width / 2 + dp(settings.islandTrimX)
            top = centerY - height / 2 + dp(settings.islandTrimY)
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

    /** Активный остров: широкая капсула, растёт из пилюли вниз. */
    private fun activeBox(pill: PillBox): PillBox {
        val screenW = displayWidth()
        val screenH = displayHeight()
        val width = dp(IslandSpec.activeWidth.value)
        val height = dp(IslandSpec.activeHeight.value)
        val center = pill.left + pill.width / 2
        val left = (center - width / 2).coerceIn(dp(6), (screenW - width - dp(6)).coerceAtLeast(dp(6)))
        val top = (pill.top + dp(2)).coerceIn(0, (screenH - height - dp(12)).coerceAtLeast(0))
        return PillBox(left, top, width, height)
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

    // ------------------------------------------------------------- открытие

    private fun openChat() {
        if (expanded || closing) return
        com.rose.assistant.CrashLog.write("island", "open")
        // Импульс превращается в чат по этой теме; сам баннер больше не нужен.
        val nudge = ui.nudge
        nudgeShowJob?.cancel()
        ui.nudge = null
        ui.chatTopic = nudge?.title.orEmpty()
        lingerJob?.cancel()
        ui.linger = false
        ui.lingerSoft = false
        ui.collapsing = false
        ui.growOnLanding = false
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
        // Морф складывается к текущему компакту; если жизнь вернётся по пути
        // (микрофон), остров потом вырастет из пилюли, а не прыгнет размером.
        ui.growOnLanding = !islandBusy()
        ui.closeRequested = true
    }

    /**
     * Вызывается Compose строго после пружины закрытия: карточка уже сложилась
     * в компакт, поэтому окно можно безопасно сжать. Если Rose ещё говорит,
     * окно приземлится в активный остров, а не в пилюлю.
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
        ui.collapsing = false
        ui.chatTopic = ""
        ui.draft = ""
        ui.lingerSoft = false
        root?.isFocusableInTouchMode = false
        root?.clearFocus()
        activeWindow = islandBusy()
        // Сворачивали к пилюле, а Rose уже слушает: пилюля дорастёт до острова.
        // В видео и ночью не растём: человеку сейчас не до островка.
        ui.growOnLanding = ui.growOnLanding && activeWindow && ui.behavior.softLanding
        updateFrame()
        applyWindow(focusable = false)
        setupRoam()
    }

    /** Компактный остров сложился в пилюлю: сжимаем окно до её размера. */
    private fun settleCompact() {
        ui.collapsing = false
        if (expanded || closing || islandBusy()) return
        activeWindow = false
        updateFrame()
        applyWindow(focusable = false)
    }

    /** Остров занят разговором, уведомлением, задачей или послесвечением ответа. */
    private fun islandBusy(): Boolean =
        rose.status != RoseStatus.IDLE || ui.notice.isNotBlank() || ui.linger ||
            ui.taskActive || ui.nudge != null

    /**
     * Касание острова: если человек тронул послесвечение или раскрытый чат,
     * отсчёт авто-сворачивания начинается заново. Иначе остров уедет из-под
     * пальца, пока он читает ответ.
     */
    private fun touchIsland() {
        if (expanded) {
            if (ui.inputFocused || ui.typing) return
            scheduleAutoHide()
        } else if (ui.linger) {
            // Человек тронул послесвечение: окно живёт заново, но уже без спешки.
            startLinger()
        }
    }

    /** Полный чат: открываем приложение и мгновенно складываем остров. */
    private fun openApp() {
        hideKeyboard()
        finishClose()
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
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
        // Ленивый RoseViewModel нельзя собирать внутри snapshotFlow: блок
        // исполняется в read-only snapshot, а конструктор пишет state
        // (scheduleLoading). Трогаем его здесь, на главном потоке, и дальше
        // читаем уже готовый vm.
        val vm = rose
        observer = scope.launch {
            snapshotFlow {
                UiState(
                    status = vm.status,
                    partial = vm.partial,
                    banner = vm.banner,
                    notice = vm.notice,
                    level = vm.level,
                    narration = vm.narration,
                    messages = vm.messages,
                    settings = vm.settings,
                    taskActive = vm.taskActive,
                    taskStep = vm.taskStep,
                    taskMax = vm.taskMax,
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
            old.islandPillWidth != settings.islandPillWidth ||
            old.islandWidthExtra != settings.islandWidthExtra ||
            old.islandSize != settings.islandSize ||
            old.islandStyle != settings.islandStyle
        val ambientChanged = old.islandAmbient != settings.islandAmbient ||
            old.islandNudges != settings.islandNudges
        if (ambientChanged) {
            refreshBehavior()
            // Выключили импульсы прямо во время показа: убираем сразу, не ждём TTL.
            if (!settings.islandNudges) dismissNudge()
        }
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
        val busy = next.status != RoseStatus.IDLE || next.notice.isNotBlank() ||
            next.taskActive
        // Послесвечение: короткий ответ ещё пару секунд светится на острове,
        // даже если тумблер текста выключен. Тумблер решает только, видно ли
        // сам текст ответа.
        if (busy) {
            // Живой разговор или весть важнее тихого импульса: уступаем сразу,
            // не дожидаясь TTL, иначе остров продолжал бы показывать напоминание.
            nudgeShowJob?.cancel()
            ui.nudge = null
            stopLinger()
            ui.collapsing = false
        } else if (
            lastStatus == RoseStatus.SPEAKING &&
            !expanded && !closing && !next.lastReply.isNullOrBlank()
        ) {
            // Видео и ночью послесвечения нет: ответ тихо уходит в пилюлю.
            if (ui.behavior.softLanding) {
                startLinger()
            } else {
                ui.linger = false
                ui.lingerSoft = false
            }
        }
        val thinking = next.status == RoseStatus.THINKING
        val thinkingJustStarted = thinking && lastStatus != RoseStatus.THINKING
        if (thinkingJustStarted) startThinkingText() else if (!thinking) stopThinkingText()
        lastStatus = next.status
        // Текст живёт только в активном острове; пилюля в покое молчит.
        ui.pillText = when {
            next.notice.isNotBlank() -> next.notice
            next.status == RoseStatus.LISTENING -> next.partial.ifBlank { "Слушаю…" }
            next.status == RoseStatus.THINKING -> IslandCopy.thinking(thinkElapsed())
            next.status == RoseStatus.SPEAKING -> next.narration.ifBlank {
                next.lastReply.orEmpty().ifBlank { "Говорю…" }
            }
            next.taskActive && next.taskMax > 0 -> "шаг ${next.taskStep} из ${next.taskMax}"
            ui.linger -> when {
                settings.islandShowReply -> next.lastReply.orEmpty()
                else -> IslandCopy.lingerHint()
            }
            else -> ""
        }
        // Активность растягивает окно в широкий остров; тишина складывает его.
        val windowActive = busy || ui.linger || ui.nudge != null
        if (!expanded && !closing) {
            if (windowActive && !activeWindow) {
                activeWindow = true
                updateFrame()
                applyWindow(focusable = false)
            } else if (!windowActive && activeWindow && !ui.collapsing) {
                ui.collapsing = true
            }
        }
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
        // Ночью и в видео чат сворачивается быстрее, в учёбе — заметно позже.
        val seconds = (settings.islandAutoHide * ui.behavior.autoHideScale)
            .roundToInt()
            .coerceAtLeast(3)
        hideJob = scope.launch {
            delay(seconds * 1000L)
            if (ui.inputFocused || ui.typing) return@launch
            if (expanded && !closing) closeChat()
        }
    }

    // ------------------------------------------------- послесвечение и статус

    /**
     * Послесвечение в две фазы: сначала ответ (или «Слушаю, если что…»), потом
     * мягкое затухание. Длительность берётся у поведения: ночью короче, в учёбе
     * дольше, в видео послесвечения нет вовсе.
     */
    private fun startLinger() {
        lingerJob?.cancel()
        ui.linger = true
        ui.lingerSoft = false
        val total = ui.behavior.lingerMs.coerceIn(900L, 8_000L)
        val softAt = (total * 0.6f).toLong()
        lingerJob = scope.launch {
            delay(softAt)
            ui.lingerSoft = true
            delay(total - softAt)
            ui.linger = false
            ui.lingerSoft = false
            if (!islandBusy() && !expanded && !closing) ui.collapsing = true
        }
    }

    private fun stopLinger() {
        lingerJob?.cancel()
        lingerJob = null
        ui.linger = false
        ui.lingerSoft = false
    }

    /**
     * «Думаю…» не должно врать на длинном запросе. Таймер живёт в службе:
     * композиция пересоздаётся, а фраза обязана доехать до второй и третьей
     * ступени даже если окно пересобралось.
     */
    private fun startThinkingText() {
        thinkJob?.cancel()
        thinkStartedAt = SystemClock.elapsedRealtime()
        thinkJob = scope.launch {
            delay(IslandCopy.THINK_DEEP_MS)
            if (ui.notice.isBlank() && rose.status == RoseStatus.THINKING) {
                ui.pillText = IslandCopy.thinking(thinkElapsed())
            }
            delay(IslandCopy.THINK_LONG_MS - IslandCopy.THINK_DEEP_MS)
            if (ui.notice.isBlank() && rose.status == RoseStatus.THINKING) {
                ui.pillText = IslandCopy.thinking(thinkElapsed())
            }
        }
    }

    private fun stopThinkingText() {
        thinkJob?.cancel()
        thinkJob = null
        thinkStartedAt = 0L
    }

    private fun thinkElapsed(): Long =
        if (thinkStartedAt <= 0L) 0L else SystemClock.elapsedRealtime() - thinkStartedAt

    // ------------------------------------------------------- тихий контекст

    private fun startAmbient() {
        if (ambientJob?.isActive == true) return
        ambientJob = scope.launch {
            while (isActive) {
                runCatching { refreshBehavior() }
                    .onFailure { com.rose.assistant.CrashLog.write("island", "behavior failed: $it") }
                runCatching { maybeNudge() }
                    .onFailure { com.rose.assistant.CrashLog.write("island", "nudge failed: $it") }
                delay(60_000L)
            }
        }
    }

    private fun refreshBehavior() {
        if (!::behavior.isInitialized) return
        behavior.update(settings.islandAmbient, settings.islandNudges)
        behavior.onForeground(RoseEyes.foreground())
        val next = behavior.refresh()
        if (next != ui.behavior) ui.behavior = next
    }

    /**
     * Один тик тихого импульса. Проверяем не «есть ли напоминание», а «уместно
     * ли сейчас»: покой, экран включён, зона разрешает, человек ничего не делает.
     */
    private suspend fun maybeNudge() {
        if (!settings.islandNudges || expanded || closing || ui.collapsing) return
        if (ui.nudge != null || islandBusy()) return
        if (!ui.behavior.nudges) return
        if (!screenOn()) return
        val now = System.currentTimeMillis()
        val reminder = withContext(Dispatchers.IO) {
            runCatching { reminders.upcoming(now).firstOrNull() }
                .getOrNull()
        }
        if (reminder == null) {
            // Напоминаний рядом нет: изредка вспоминаем незакрытый сюжет.
            maybeThreadNudge(now)
            return
        }
        val delta = reminder.at - now
        if (delta <= 0L || delta > NUDGE_WINDOW_MS) return
        val minutes = (delta / 60_000L).toInt().coerceAtLeast(1)
        val nudge = AmbientNudge(
            id = "reminder:${reminder.id}:${reminder.at}",
            title = IslandCopy.nudgeTitle(reminder.text, minutes),
            topic = reminder.text,
            priority = 2,
            reason = "reminder",
        )
        if (!nudges.offer(nudge, now)) return
        showNudge(nudge)
    }

    /**
     * Тихое «кстати» про незакрытый сюжет. Правила жёсткие: только нить без
     * единого возврата, только после двух суток тишины и не чаще общего лимита
     * в две реплики в час. После показа счётчик возвратов растёт, и второй раз
     * та же тема сама не всплывёт.
     */
    private suspend fun maybeThreadNudge(now: Long) {
        val thread = withContext(Dispatchers.IO) {
            runCatching {
                threads.open().firstOrNull {
                    it.returns == 0 && it.lastAt > 0 && now - it.lastAt > THREAD_PAUSE_MS
                }
            }.getOrNull()
        } ?: return
        val nudge = AmbientNudge(
            id = "thread:${thread.title.hashCode()}:${thread.returns}",
            title = IslandCopy.threadTitle(thread.title),
            topic = thread.title,
            priority = 1,
            reason = "thread",
        )
        if (!nudges.offer(nudge, now)) return
        withContext(Dispatchers.IO) { runCatching { threads.markReturn(thread.title) } }
        showNudge(nudge)
    }

    /**
     * Показ импульса: сначала окно, потом содержимое. Новая капсула не должна
     * на кадр оказаться шире окна и обрезаться. Геометрия меняется только на
     * границе события, в кадрах пружины WindowManager не трогаем.
     */
    private fun showNudge(nudge: AmbientNudge) {
        com.rose.assistant.CrashLog.write("island", "nudge ${nudge.id}")
        nudgeShowJob?.cancel()
        // Если компакт как раз складывался, отменяем уход: импульс и есть
        // новая причина остаться. Окно при этом уже активно.
        ui.collapsing = false
        activeWindow = true
        updateFrame()
        applyWindow(focusable = false)
        ui.nudge = nudge
        nudgeShowJob = scope.launch {
            delay(nudge.ttlMs)
            dismissNudge()
        }
    }

    private fun dismissNudge() {
        nudgeShowJob?.cancel()
        nudgeShowJob = null
        if (ui.nudge == null) return
        ui.nudge = null
        if (!islandBusy() && !expanded && !closing) ui.collapsing = true
    }

    private fun screenOn(): Boolean = runCatching {
        (getSystemService(POWER_SERVICE) as? PowerManager)?.isInteractive ?: true
    }.getOrDefault(true)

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
            RoseStatus.THINKING -> IslandCopy.thinking(thinkElapsed())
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
        runCatching { unregisterReceiver(screenReceiver) }
        observer?.cancel()
        roamJob?.cancel()
        hideJob?.cancel()
        ambientJob?.cancel()
        thinkJob?.cancel()
        nudgeShowJob?.cancel()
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
        /** Напоминание всплывает, когда до него меньше получаса. */
        private const val NUDGE_WINDOW_MS = 30 * 60_000L
        /** Сюжет трогаем не раньше, чем через двое суток тишины. */
        private const val THREAD_PAUSE_MS = 48 * 60 * 60_000L
        /** Метка сборки в логе: по ней видно, какой APK реально стоит. */
        private const val BUILD_TAG = "ambient"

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
