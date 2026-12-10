package com.rose.assistant.wake

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.rose.assistant.CrashLog
import com.rose.assistant.MainActivity
import com.rose.assistant.R
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.ui.IslandService
import com.rose.assistant.voice.MicArbiter
import com.rose.assistant.voice.VoiceFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * Слушает слово «Роуз» в фоне и открывает чат, чтобы можно было сразу говорить.
 * Детектор работает на телефоне, аудио никуда не уходит.
 *
 * Микрофоном владеет [MicArbiter]: человека слушает диктовка, Rose говорит,
 * детектор ждёт. После речи Rose микрофон возвращается детектору с короткой
 * паузой, чтобы он не услышал хвост собственного голоса.
 */
class WakeWordService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Служба жива и хочет слушать; пауза микрофона это не отменяет. */
    @Volatile private var listeningWanted = false
    @Volatile private var running = false
    @Volatile private var lastTriggerAt = 0L
    @Volatile private var inForeground = false
    /** Тихая попытка: ретраи после загрузки не будят человека уведомлением. */
    @Volatile private var quietFailure = false

    @Volatile private var record: AudioRecord? = null
    @Volatile private var worker: Job? = null
    @Volatile private var resumeJob: Job? = null

    /**
     * Единственный слушатель арбитра: микрофон либо наш, либо чужой.
     * Никаких интентов pause/resume между службами больше нет.
     */
    private val micListener: (MicArbiter.Owner) -> Unit = { owner ->
        when (owner) {
            MicArbiter.Owner.WAKE -> if (listeningWanted) startLoop()
            MicArbiter.Owner.NONE -> scheduleResume()
            else -> pauseLoop()
        }
    }

    override fun onCreate() {
        super.onCreate()
        alive = true
        MicArbiter.addListener(micListener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Если foreground не поднялся (Android не даёт микрофон из фона после
        // перезагрузки), дальше не идём: без foreground цикл микрофона нельзя.
        quietFailure = intent?.getBooleanExtra(EXTRA_QUIET, false) == true
        if (!startForegroundCompat()) return START_NOT_STICKY
        listeningWanted = true
        when (MicArbiter.owner) {
            MicArbiter.Owner.NONE -> MicArbiter.acquire(MicArbiter.Owner.WAKE)
            MicArbiter.Owner.WAKE -> startLoop()
            // Человек как раз говорит или Rose озвучивает ответ: не отбираем.
            else -> CrashLog.write("wake", "mic busy: ${MicArbiter.owner}")
        }
        return START_STICKY
    }


    private fun startForegroundCompat(): Boolean {
        if (inForeground) return true
        val manager = getSystemService(NotificationManager::class.java)
        if (manager != null && manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Слово «Роуз»", NotificationManager.IMPORTANCE_LOW),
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
            .setContentTitle("Rose слушает")
            .setContentText("Скажи «Роуз», чтобы позвать")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
            inForeground = true
            // Слух поднялся: снимаем старое «не слышу», если оно висело.
            NotificationManagerCompat.from(this).cancel(ALERT_ID)
            true
        } catch (e: Throwable) {
            lastBlockedReason = e.javaClass.simpleName
            CrashLog.write("wake", "foreground failed: $e")
            // Android 15/16 запрещает микрофон-сервис из фона. Честно говорим
            // человеку, что делать, вместо молчаливой глухоты после перезагрузки.
            // На тихих ретраях молчим: следующая ступень может сработать через
            // пару секунд, и пугать человека раньше времени незачем.
            if (!quietFailure) postNoMicNotification(this)
            stopSelf()
            false
        }
    }

    private fun pauseLoop() {
        running = false
        try {
            record?.stop()
        } catch (_: Throwable) {
        }
        CrashLog.write("wake", "mic paused (${MicArbiter.owner.name})")
    }

    /**
     * Микрофон освободился: возвращаем детектору после короткой паузы, чтобы
     * не поймать хвост речи Rose. Если за это время микрофон снова заняли,
     * ничего не отбираем.
     */
    private fun scheduleResume() {
        if (!listeningWanted) return
        resumeJob?.cancel()
        resumeJob = scope.launch {
            delay(MicArbiter.AFTER_SPEECH_MS)
            if (!listeningWanted) return@launch
            when (MicArbiter.owner) {
                MicArbiter.Owner.NONE -> MicArbiter.acquire(MicArbiter.Owner.WAKE)
                MicArbiter.Owner.WAKE -> startLoop()
                else -> Unit
            }
        }
    }

    @Synchronized
    private fun startLoop() {
        if (worker?.isActive == true) return
        if (!listeningWanted) return
        if (MicArbiter.owner != MicArbiter.Owner.WAKE) return
        // Слуху нужна русская модель распознавания: ею проверяется имя.
        if (!VoiceFiles.asrInstalled(this)) {
            CrashLog.write("wake", "нет модели распознавания")
            stopSelf()
            return
        }
        running = true
        worker = scope.launch {
            val minBuffer = AudioRecord.getMinBufferSize(
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(3200)

            val rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuffer * 2,
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                CrashLog.write("wake", "mic init failed")
                running = false
                stopSelf()
                return@launch
            }

            record = rec
            rec.startRecording()
            CrashLog.write("wake", "mic on")
            val verifier = WakeVerifier(this@WakeWordService)
            val buffer = ShortArray(1600)
            // Диагностика микрофона: уровень раз в десять секунд. Когда слово
            // стабильно работает, строку можно убрать.
            var levelSum = 0.0
            var levelPeak = 0
            var levelBuffers = 0
            var lastLevelAt = System.currentTimeMillis()
            try {
                while (running) {
                    val count = rec.read(buffer, 0, buffer.size)
                    if (count <= 0) continue
                    var chunk = 0.0
                    for (index in 0 until count) {
                        val value = buffer[index].toDouble()
                        chunk += value * value
                    }
                    val rms = kotlin.math.sqrt(chunk / count)
                    levelSum += rms
                    levelBuffers++
                    if (rms > levelPeak) levelPeak = rms.toInt()
                    val now = System.currentTimeMillis()
                    // Единственный судья: русская проверка имени. Английский
                    // детектор снят: он ловил «рос» и «раз» в обычной речи.
                    val heard = verifier.feed(buffer, count)
                    if (heard != null) lastHeard = heard.take(80)
                    if (heard != null && WakeWords.matches(heard)) {
                        if (now - lastTriggerAt > 4000) {
                            lastTriggerAt = now
                            triggers++
                            CrashLog.write("wake", "keyword (asr): «${heard.take(60)}»")
                            verifier.reset()
                            onWake()
                        }
                    }
                    if (now - lastLevelAt >= LEVEL_LOG_MS) {
                        val avg = if (levelBuffers > 0) (levelSum / levelBuffers).toInt() else 0
                        CrashLog.write("wake", "mic level avg=$avg peak=$levelPeak")
                        levelSum = 0.0
                        levelPeak = 0
                        levelBuffers = 0
                        lastLevelAt = now
                    }
                }
            } catch (t: Throwable) {
                CrashLog.write("wake", "loop failed: $t")
            } finally {
                record = null
                running = false
                try {
                    rec.stop()
                } catch (_: Throwable) {
                }
                rec.release()
                CrashLog.write("wake", "mic off")
            }
        }
    }

    private fun onWake() {
        // Экран горит и островок включён: не вырываем человека из приложения,
        // а будим пилюлю на камере. Она слушает и отвечает голосом.
        val store = SettingsStore(this).load()
        val screenOn = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
        if (store.islandEnabled && screenOn && IslandService.wake(this)) {
            CrashLog.write("wake", "просыпаюсь в островке")
            return
        }
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
            putExtra(EXTRA_WAKE, true)
        }
        try {
            startActivity(intent)
        } catch (_: Throwable) {
            // Если система не дала открыть окно, человек всё равно увидит уведомление службы.
        }
    }

    override fun onDestroy() {
        alive = false
        inForeground = false
        listeningWanted = false
        running = false
        resumeJob?.cancel()
        MicArbiter.removeListener(micListener)
        // Служба уходит: микрофон освобождаем, иначе диктовка останется
        // без звука до перезапуска процесса.
        MicArbiter.release(MicArbiter.Owner.WAKE)
        try {
            record?.stop()
        } catch (_: Throwable) {
        }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val EXTRA_WAKE = "wake"

        private const val CHANNEL = "rose_wake"
        private const val ALERT_CHANNEL = "rose_wake_alert"
        private const val NOTIFICATION_ID = 7311
        private const val ALERT_ID = 7312
        private const val EXTRA_QUIET = "quiet"
        /** Как часто писать в лог уровень микрофона при диагностике. */
        private const val LEVEL_LOG_MS = 10_000L
        /** Не чаще одного напоминания в десять минут: ретраи не спамят. */
        private const val ALERT_PAUSE_MS = 10 * 60_000L

        @Volatile private var alive = false
        @Volatile private var lastAlertAt = 0L
        @Volatile private var lastBlockedReason = ""
        /** Что проверка слышала последний раз: для экрана настроек. */
        @Volatile private var lastHeard = ""
        @Volatile private var triggers = 0

        /** Слух реально работает, а не просто «службу попросили стартовать». */
        fun isRunning(): Boolean = alive

        /** Последнее распознанное обращение, даже если имя не совпало. */
        fun lastHeard(): String = lastHeard

        /** Сколько раз имя реально будило Rose с запуска службы. */
        fun triggerCount(): Int = triggers

        /** Почему слух не поднялся: для настроек и честного уведомления. */
        fun blockedReason(): String = lastBlockedReason

        /**
         * Android 15/16 не даёт поднять микрофон-сервис из фона (например, после
         * перезагрузки). Сообщаем человеку, что делать, вместо тихой глухоты.
         */
        private fun postNoMicNotification(context: Context) {
            val now = System.currentTimeMillis()
            if (now - lastAlertAt < ALERT_PAUSE_MS) return
            lastAlertAt = now
            try {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (manager != null && manager.getNotificationChannel(ALERT_CHANNEL) == null) {
                    manager.createNotificationChannel(
                        NotificationChannel(
                            ALERT_CHANNEL,
                            "Роуз не слышит",
                            NotificationManager.IMPORTANCE_DEFAULT,
                        ),
                    )
                }
                val open = PendingIntent.getActivity(
                    context,
                    1,
                    Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                val notification = NotificationCompat.Builder(context, ALERT_CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("Роуз не слышит")
                    .setContentText("Android не дал микрофон в фоне. Нажми, чтобы включить слух.")
                    .setContentIntent(open)
                    .addAction(R.drawable.ic_notification, "Включить слух", open)
                    .setAutoCancel(true)
                    .setSilent(true)
                    .build()
                NotificationManagerCompat.from(context).notify(ALERT_ID, notification)
            } catch (_: Throwable) {
                // Уведомление не критично: приложение всё равно поднимется при открытии.
            }
        }

        /**
         * Запуск с причиной: по логу видно, какая ступень сработала после
         * перезагрузки. Возвращает true, если службу удалось попросить стартовать;
         * отказ системы при самом foreground всплывёт в [blockedReason].
         */
        fun start(context: Context, reason: String = "activity", quiet: Boolean = false): Boolean {
            if (!VoiceFiles.asrInstalled(context)) {
                lastBlockedReason = "нет модели распознавания"
                return false
            }
            if (alive) {
                CrashLog.write("wake", "start skipped ($reason): уже слушаю")
                return true
            }
            return try {
                CrashLog.write("wake", "start ($reason${if (quiet) ", тихо" else ""})")
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, WakeWordService::class.java)
                        .putExtra(EXTRA_QUIET, quiet),
                )
                true
            } catch (e: Throwable) {
                lastBlockedReason = e.javaClass.simpleName
                CrashLog.write("wake", "start failed ($reason): $e")
                if (!quiet) postNoMicNotification(context)
                false
            }
        }

        /** Честный финал лестницы: все попытки провалились, зовём человека. */
        fun notifyBlocked(context: Context) {
            if (alive) return
            postNoMicNotification(context)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }

        fun startIfEnabled(context: Context, reason: String = "activity") {
            if (SettingsStore(context).load().wakeEnabled) start(context, reason)
        }
    }
}
