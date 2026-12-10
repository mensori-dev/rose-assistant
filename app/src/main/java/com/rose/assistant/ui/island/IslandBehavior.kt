package com.rose.assistant.ui.island

import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.PowerManager
import com.rose.assistant.inbox.RoseNotificationListener
import java.time.LocalTime

/**
 * Где сейчас живёт человек и насколько островку уместно быть заметным.
 * QUIET перекрывает остальные зоны: ночью даже важное ждёт до утра.
 */
enum class IslandZone { QUIET, MEDIA, READING, NORMAL }

/**
 * Настройка поведения островка под контекст, а не под экран. Здесь только
 * числа и зона: геометрию окна и свечение по-прежнему считают служба и
 * Compose, контроллер ничего не рисует.
 *
 * glow — множитель к яркости свечения, не абсолютная альфа.
 * lingerMs — сколько ответ висит после речи.
 * autoHideScale — множитель к настройке авто-скрытия мини-чата.
 * softLanding — показывать ли послесвечение вообще.
 */
data class IslandBehavior(
    val zone: IslandZone = IslandZone.NORMAL,
    val glow: Float = 1f,
    val lingerMs: Long = 2_500L,
    val autoHideScale: Float = 1f,
    val nudges: Boolean = true,
    val softLanding: Boolean = true,
)

/**
 * Лёгкий контроллер контекста: время суток, экран, активное приложение и
 * медиа. Ничего не пишет на диск и не логирует чужие пакеты: имя приложения
 * живёт в памяти до следующего переключения окна.
 *
 * Если доступности нет, пакет просто null, и остаются время, экран и медиа.
 */
class IslandBehaviorController(private val context: Context) {

    private var ambient = true
    private var nudgesEnabled = true
    private var foreground: String? = null

    fun update(ambient: Boolean, nudges: Boolean) {
        this.ambient = ambient
        this.nudgesEnabled = nudges
    }

    /** Служба доступности сообщает только имя пакета, без истории. */
    fun onForeground(pkg: String?) {
        foreground = pkg
    }

    fun refresh(now: LocalTime = LocalTime.now()): IslandBehavior {
        if (!ambient) {
            return IslandBehavior(zone = IslandZone.NORMAL, nudges = nudgesEnabled)
        }
        val night = now >= QUIET_FROM || now < QUIET_TO
        val zone = when {
            mediaPlaying() -> IslandZone.MEDIA
            else -> classify(foreground)
        }
        var behavior = when (zone) {
            // Видео и игры: островок не отвлекает, ответ просто уходит в пилюлю.
            IslandZone.MEDIA -> IslandBehavior(
                zone = zone,
                glow = 0.45f,
                lingerMs = 1_200L,
                autoHideScale = 0.6f,
                nudges = false,
                softLanding = false,
            )
            // Учёба и текст: ответ можно перечитать и ткнуть в него дольше.
            IslandZone.READING -> IslandBehavior(
                zone = zone,
                glow = 0.95f,
                lingerMs = 6_000L,
                autoHideScale = 1.5f,
                nudges = true,
                softLanding = true,
            )
            IslandZone.QUIET -> quietBehavior()
            IslandZone.NORMAL -> IslandBehavior(zone = zone)
        }
        if (night) {
            behavior = behavior.copy(
                zone = IslandZone.QUIET,
                glow = minOf(behavior.glow, 0.45f),
                lingerMs = minOf(behavior.lingerMs, 1_400L),
                autoHideScale = minOf(behavior.autoHideScale, 0.6f),
                nudges = false,
                softLanding = false,
            )
        }
        if (!nudgesEnabled) behavior = behavior.copy(nudges = false)
        if (!screenInteractive()) behavior = behavior.copy(nudges = false)
        return behavior
    }

    private fun quietBehavior(): IslandBehavior = IslandBehavior(
        zone = IslandZone.QUIET,
        glow = 0.45f,
        lingerMs = 1_400L,
        autoHideScale = 0.6f,
        nudges = false,
        softLanding = false,
    )

    private fun screenInteractive(): Boolean = runCatching {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        power?.isInteractive ?: true
    }.getOrDefault(true)

    /**
     * Активное воспроизведение именно на переднем плане. Фоновая музыка не
     * должна выключать послесвечение ответа: человек слушает Spotify, но
     * разговаривает с Rose. Если контекст приложения неизвестен (доступность
     * выключена), считаем любой-playing медиа поводом не мешать.
     */
    private fun mediaPlaying(): Boolean = runCatching {
        val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            ?: return@runCatching false
        val listener = ComponentName(context, RoseNotificationListener::class.java)
        val front = foreground
        manager.getActiveSessions(listener).any { controller ->
            controller.playbackState?.state == PlaybackState.STATE_PLAYING &&
                (front == null || controller.packageName == front)
        }
    }.getOrDefault(false)

    /**
     * Категория приложения от самого разработчика работает лучше списка имён,
     * но выставляют её не все, поэтому сначала точные пакеты.
     */
    private fun classify(pkg: String?): IslandZone {
        if (pkg.isNullOrBlank()) return IslandZone.NORMAL
        if (pkg in READING_PACKAGES) return IslandZone.READING
        if (pkg in MEDIA_PACKAGES) return IslandZone.MEDIA
        val category = runCatching {
            context.packageManager.getApplicationInfo(pkg, 0).category
        }.getOrNull()
        return when (category) {
            ApplicationInfo.CATEGORY_GAME,
            ApplicationInfo.CATEGORY_VIDEO,
            ApplicationInfo.CATEGORY_AUDIO,
            -> IslandZone.MEDIA
            ApplicationInfo.CATEGORY_PRODUCTIVITY,
            ApplicationInfo.CATEGORY_NEWS,
            -> IslandZone.READING
            else -> IslandZone.NORMAL
        }
    }

    companion object {
        /** Ночь: с 23:00 до 07:30 островок не будит и не зовёт. */
        val QUIET_FROM: LocalTime = LocalTime.of(23, 0)
        val QUIET_TO: LocalTime = LocalTime.of(7, 30)

        /** Осторожный список: только то, что точно видео или игра. */
        private val MEDIA_PACKAGES = setOf(
            "com.google.android.youtube",
            "com.google.android.apps.youtube.kids",
            "com.netflix.mediaclient",
            "tv.twitch.android.app",
            "com.spotify.music",
            "org.videolan.vlc",
            "ru.kinopoisk",
            "ru.ivi.client",
            "ru.rutube.app",
            "com.disney.disneyplus",
            "com.amazon.avod.thirdpartyclient",
            "ru.megogo",
            "ru.okko.androidtv",
            "ru.wink.android",
            "com.mojang.minecraftpe",
        )

        /** Текст, заметки и учёба: ответ стоит подержать подольше. */
        private val READING_PACKAGES = setOf(
            "notion.id",
            "com.google.android.apps.docs",
            "com.google.android.apps.docs.editors.docs",
            "com.google.android.apps.docs.editors.sheets",
            "com.google.android.apps.docs.editors.slides",
            "com.google.android.keep",
            "md.obsidian",
            "com.evernote",
            "com.microsoft.office.onenote",
            "com.adobe.reader",
            "com.google.android.apps.books",
            "com.flyersoft.moonreader",
            "org.geometerplus.zlibrary.ui.android",
            "ru.litres.android",
        )
    }
}
