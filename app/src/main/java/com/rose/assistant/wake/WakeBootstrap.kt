package com.rose.assistant.wake

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import com.rose.assistant.CrashLog
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.ui.IslandService

/**
 * Запуск слуха после перезагрузки, когда Android не даёт микрофон из фона.
 *
 * Android 14+ запрещает создавать микрофонный foreground-сервис, пока у
 * приложения нет видимого окна. После загрузки окна нет, поэтому запуск идёт
 * лестницей:
 *
 * 1. островок (specialUse) поднимается первым и кладёт видимый оверлей;
 * 2. сразу после этого пробуем слух: видимый оверлей входит в исключения
 *    для фонового старта, и на части сборок этого хватает;
 * 3. если система всё равно отказала, повторяем при включении экрана, при
 *    разблокировке и когда подключилась служба доступности;
 * 4. финальный честный отказ: уведомление с кнопкой, которая открывает Rose.
 *    Открытое приложение это гарантированный путь: микрофонный сервис
 *    стартует из видимой активности.
 *
 * Повторы редкие и с паузой: неудачные попытки не должны ни жрать батарею,
 * ни превращаться в поток уведомлений.
 */
object WakeBootstrap {

    private const val BOOT_RETRY_1_MS = 4_000L
    private const val BOOT_RETRY_2_MS = 15_000L
    private const val SCREEN_RETRY_PAUSE_MS = 60_000L

    private val handler = Handler(Looper.getMainLooper())
    private var lastScreenAttemptAt = 0L

    /** Перезагрузка, обновление пакета, смена времени: поднимаем всё заново. */
    fun afterBoot(context: Context) {
        val app = context.applicationContext
        val settings = SettingsStore(app).load()
        if (!settings.wakeEnabled && !settings.islandEnabled) return

        // Островок первым: без видимого окна у слуха нет шансов.
        if (settings.islandEnabled) IslandService.startIfEnabled(app)
        attempt(app, "boot", quiet = true)

        // Система могла ещё не показать оверлей: повторяем чуть позже.
        retryLater(app, "boot-retry-1", BOOT_RETRY_1_MS)
        retryLater(app, "boot-retry-2", BOOT_RETRY_2_MS, last = true)
    }

    /** Островок лёг на экран: приложение снова видимо, пробуем слух. */
    fun onIslandVisible(context: Context) {
        attempt(context.applicationContext, "island", quiet = true)
    }

    /** Экран включили или телефон разблокировали: ещё одна ступень. */
    fun onScreenOn(context: Context) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        if (now - lastScreenAttemptAt < SCREEN_RETRY_PAUSE_MS) return
        lastScreenAttemptAt = now
        attempt(app, "screen", quiet = true)
    }

    /** Rose открыта: здесь система точно разрешает микрофон. */
    fun onActivityVisible(context: Context) {
        attempt(context.applicationContext, "activity")
    }

    /** Подключилась служба доступности: ещё один момент, когда мы не в фоне. */
    fun onAccessibilityConnected(context: Context) {
        attempt(context.applicationContext, "eyes", quiet = true)
    }

    /** Одна попытка. Все причины попадают в лог, чтобы видеть, что сработало. */
    fun attempt(context: Context, reason: String, quiet: Boolean = false) {
        val app = context.applicationContext
        if (!SettingsStore(app).load().wakeEnabled) return
        if (WakeWordService.isRunning()) return
        val screenOn = runCatching {
            (app.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isInteractive
        }.getOrNull() ?: true
        if (!screenOn && reason != "boot") {
            CrashLog.write("wake", "skip ($reason): экран выключен")
            return
        }
        WakeWordService.start(app, reason, quiet = quiet)
    }

    private fun retryLater(context: Context, reason: String, delayMs: Long, last: Boolean = false) {
        handler.postDelayed({
            attempt(context, reason, quiet = true)
            // Финальная ступень: если слух так и не поднялся, человек должен
            // узнать об этом, а не гадать, почему Rose молчит.
            if (last && !WakeWordService.isRunning()) {
                WakeWordService.notifyBlocked(context)
            }
        }, delayMs)
    }
}
