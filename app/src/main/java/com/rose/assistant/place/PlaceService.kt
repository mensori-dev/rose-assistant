package com.rose.assistant.place

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.rose.assistant.CrashLog
import com.rose.assistant.MainActivity
import com.rose.assistant.R
import com.rose.assistant.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Наблюдатель места. Работает только когда человек включил «понимать, где я»
 * и дал разрешение. Раз в несколько минут берёт координаты и спрашивает
 * у OpenStreetMap, что это за место.
 *
 * Батарея: обновления редкие (5 минут, 120 метров), запросы к OSM кэшируются,
 * ночью служба ничего не ищет без нужды. Координаты остаются на телефоне.
 */
class PlaceService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var manager: LocationManager
    private var resolveJob: Job? = null

    @Volatile private var lastFixAt = 0L
    @Volatile private var lastResolveAt = 0L
    @Volatile private var inForeground = false
    @Volatile private var lastText = ""

    private val listener = LocationListener { location -> onLocation(location) }

    override fun onCreate() {
        super.onCreate()
        running = true
        manager = getSystemService(LOCATION_SERVICE) as LocationManager
        PlaceState.load(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!startForegroundCompat()) return START_NOT_STICKY
        requestUpdates()
        return START_STICKY
    }

    private fun startForegroundCompat(): Boolean {
        if (inForeground) return true
        val manager = getSystemService(NotificationManager::class.java)
        if (manager != null && manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Rose понимает место", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else {
            0
        }
        val phrase = PlaceState.phrase(this) ?: "ищу тебя"
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Rose рядом")
            .setContentText("Сейчас: $phrase")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
            inForeground = true
            true
        } catch (error: Throwable) {
            CrashLog.write("place", "foreground failed: $error")
            stopSelf()
            false
        }
    }

    private fun requestUpdates() {
        if (!hasLocationPermission()) {
            CrashLog.write("place", "нет разрешения на геолокацию")
            updateNotification("нет разрешения")
            return
        }
        updateNotification("ищу тебя")
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        var requested = 0
        for (provider in providers) {
            val enabled = runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
            if (!enabled) continue
            try {
                manager.requestLocationUpdates(
                    provider,
                    INTERVAL_MS,
                    MIN_DISTANCE_M,
                    listener,
                    Looper.getMainLooper(),
                )
                requested++
            } catch (error: Throwable) {
                CrashLog.write("place", "updates $provider: $error")
            }
        }
        // Последняя известная точка: контекст появляется сразу, не через 5 минут.
        val last = providers
            .mapNotNull { provider ->
                runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
            }
            .maxByOrNull { it.time }
        if (last != null) onLocation(last)
        if (requested == 0) {
            CrashLog.write("place", "нет доступных провайдеров")
            updateNotification("геолокация выключена")
        }
    }

    private fun onLocation(location: Location) {
        val now = System.currentTimeMillis()
        lastFixAt = now
        if (now - lastResolveAt < RESOLVE_PAUSE_MS) return
        lastResolveAt = now
        val lat = location.latitude
        val lon = location.longitude
        CrashLog.write("place", "fix ${"%.4f".format(lat)},${"%.4f".format(lon)}")
        resolveJob?.cancel()
        resolveJob = scope.launch {
            val place = withContext(Dispatchers.IO) {
                runCatching { PlacesClient.resolve(this@PlaceService, lat, lon) }.getOrNull()
            }
            if (place == null) {
                // Место не размечено на карте. Честно оставляем прошлую метку
                // и пишем, что не поняли, вместо выдуманного «в магазине».
                CrashLog.write("place", "место не распознано")
                updateNotification("не поняла, где ты")
                return@launch
            }
            PlaceState.save(this@PlaceService, place.label, place.category, lat, lon)
            val phrase = PlaceState.phrase(this@PlaceService) ?: place.label
            CrashLog.write("place", "сейчас: $phrase (${place.category})")
            updateNotification(phrase)
            // Поручение этой категории: один раз за визит, с кнопками.
            val errand = ErrandStore(this@PlaceService).nearby(place.category)
            if (errand != null) {
                CrashLog.write("place", "поручение рядом: ${errand.title}")
                ErrandReceiver.notify(this@PlaceService, errand)
            }
        }
    }

    private fun updateNotification(text: String) {
        if (text == lastText) return
        lastText = text
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Rose рядом")
            .setContentText("Сейчас: $text")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .build()
        runCatching { NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification) }
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    override fun onDestroy() {
        running = false
        inForeground = false
        runCatching { manager.removeUpdates(listener) }
        resolveJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "rose_place"
        private const val NOTIFICATION_ID = 7331
        /** Двести метров и пять минут: понимать место, а не следить за шагами. */
        private const val INTERVAL_MS = 5 * 60_000L
        private const val MIN_DISTANCE_M = 120f
        /** Не чаще одного запроса к карте в минуту. */
        private const val RESOLVE_PAUSE_MS = 60_000L

        @Volatile private var running = false

        fun isRunning(): Boolean = running

        fun start(context: Context) {
            if (!SettingsStore(context).load().placeEnabled) return
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, PlaceService::class.java),
                )
            } catch (error: Throwable) {
                CrashLog.write("place", "start failed: $error")
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PlaceService::class.java))
        }

        fun startIfEnabled(context: Context) {
            val enabled = SettingsStore(context).load().placeEnabled
            CrashLog.write("place", "startIfEnabled enabled=$enabled")
            if (enabled) start(context)
        }
    }
}
