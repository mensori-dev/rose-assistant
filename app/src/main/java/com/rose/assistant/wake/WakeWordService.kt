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
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.rose.assistant.CrashLog
import com.rose.assistant.MainActivity
import com.rose.assistant.R
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.ui.IslandService
import com.rose.assistant.voice.VoiceFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

/**
 * Слушает слово «Роуз» в фоне и открывает чат, чтобы можно было сразу говорить.
 * Детектор работает на телефоне, аудио никуда не уходит.
 *
 * Микрофон отпускается (pauseMic), пока человек говорит в чате или Rose
 * озвучивает ответ: Android отдаёт звук только одному захватчику, иначе
 * распознаватель получает тишину. После разговора микрофон возвращается.
 */
class WakeWordService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var paused = false
    @Volatile private var running = false
    @Volatile private var lastTriggerAt = 0L
    @Volatile private var inForeground = false

    @Volatile private var record: AudioRecord? = null
    private var spotter: KeywordSpotter? = null
    @Volatile private var worker: Job? = null

    override fun onCreate() {
        super.onCreate()
        alive = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Если foreground не поднялся (Android не даёт микрофон из фона после
        // перезагрузки), дальше не идём: без foreground цикл микрофона нельзя.
        if (!startForegroundCompat()) return START_NOT_STICKY
        when (intent?.action) {
            ACTION_PAUSE -> pauseLoop()
            ACTION_RESUME -> resumeLoop()
            else -> {
                // Обычный запуск (после загрузки, обновления или открытия приложения)
                // всегда возвращает микрофон детектору.
                paused = false
                startLoop()
            }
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
            true
        } catch (e: Throwable) {
            CrashLog.write("wake", "foreground failed: $e")
            // Android 15/16 запрещает микрофон-сервис из фона. Честно говорим
            // человеку, что делать, вместо молчаливой глухоты после перезагрузки.
            postNoMicNotification(this)
            stopSelf()
            false
        }
    }

    private fun pauseLoop() {
        paused = true
        running = false
        try {
            record?.stop()
        } catch (_: Throwable) {
        }
        CrashLog.write("wake", "mic paused")
    }

    private fun resumeLoop() {
        paused = false
        val current = worker
        if (current?.isActive == true) {
            if (running) {
                // Цикл уже слушает: микрофон и так включён, второй не нужен.
                CrashLog.write("wake", "mic resume")
                return
            }
            // Прошлый цикл ещё отпускает микрофон. Дождаться и поднять новый.
            scope.launch {
                current.join()
                if (!paused) startLoop()
            }
        } else {
            startLoop()
        }
        CrashLog.write("wake", "mic resume")
    }

    @Synchronized
    private fun startLoop() {
        if (worker?.isActive == true) return
        if (!VoiceFiles.kwsInstalled(this)) {
            stopSelf()
            return
        }
        running = true
        worker = scope.launch {
            val spotter = ensureSpotter()
            if (spotter == null) {
                running = false
                return@launch
            }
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
            val stream = spotter.createStream("")
            val buffer = ShortArray(1600)
            try {
                while (running && !paused) {
                    val count = rec.read(buffer, 0, buffer.size)
                    if (count <= 0) continue
                    val samples = FloatArray(count) { buffer[it] / 32768f }
                    stream.acceptWaveform(samples, 16000)
                    while (spotter.isReady(stream)) {
                        spotter.decode(stream)
                        val result = spotter.getResult(stream)
                        if (result.keyword.isNotEmpty()) {
                            spotter.reset(stream)
                            val now = System.currentTimeMillis()
                            if (now - lastTriggerAt > 4000) {
                                lastTriggerAt = now
                                CrashLog.write("wake", "keyword: ${result.keyword}")
                                onWake()
                            }
                            break
                        }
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
                stream.release()
                CrashLog.write("wake", "mic off")
            }
        }
    }

    private fun ensureSpotter(): KeywordSpotter? {
        spotter?.let { return it }
        val modelDir = VoiceFiles.kwsDir(this)
        val keywords = File(filesDir, "wake-keywords.txt")
        // Варианты «Роуз». Проверяем, что каждый токен реально есть в tokens.txt:
        // иначе нативная часть молча выбросит слово.
        // Короткие «▁RO S» и «▁RO Z» убраны: на лекции они ловили чужие слова
        // вроде «рос», «раз», «рост». Остались полные «роуз» и медленный вариант.
        val candidates = listOf("\u2581RO SE", "\u2581RO S E")
        val known = runCatching {
            File(modelDir, "tokens.txt").readLines(Charsets.UTF_8)
                .mapNotNull { line -> line.substringBefore(' ').takeIf { it.isNotBlank() } }
                .toSet()
        }.getOrDefault(emptySet())
        val accepted = candidates.filter { line -> line.split(' ').all { it in known } }
        if (accepted.isEmpty()) {
            CrashLog.write("wake", "нет валидных ключевых слов в tokens.txt")
            stopSelf()
            return null
        }
        keywords.writeText(accepted.joinToString("\n") + "\n", Charsets.UTF_8)
        CrashLog.write("wake", "keywords: ${accepted.joinToString(" | ")}")

        val config = KeywordSpotterConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = File(modelDir, VoiceFiles.KWS_ENCODER).absolutePath,
                    decoder = File(modelDir, VoiceFiles.KWS_DECODER).absolutePath,
                    joiner = File(modelDir, VoiceFiles.KWS_JOINER).absolutePath,
                ),
                tokens = File(modelDir, "tokens.txt").absolutePath,
                numThreads = 2,
                modelType = "zipformer2",
            ),
            keywordsFile = keywords.absolutePath,
            // Одно слово «роуз» на две слоговые части: порог держим мягким,
            // чтобы не пропускать тихую речь, а лишние варианты уже отсечены.
            keywordsScore = 1.5f,
            keywordsThreshold = 0.25f,
            numTrailingBlanks = 1,
        )

        return try {
            KeywordSpotter(config = config).also {
                spotter = it
                CrashLog.write("wake", "spotter ready")
            }
        } catch (t: Throwable) {
            CrashLog.write("wake", "spotter failed: $t")
            stopSelf()
            null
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
        paused = true
        running = false
        try {
            record?.stop()
        } catch (_: Throwable) {
        }
        if (worker?.isActive != true) {
            spotter?.release()
            spotter = null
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
        private const val ACTION_PAUSE = "com.rose.assistant.wake.action.PAUSE"
        private const val ACTION_RESUME = "com.rose.assistant.wake.action.RESUME"

        @Volatile private var alive = false

        /**
         * Android 15/16 не даёт поднять микрофон-сервис из фона (например, после
         * перезагрузки). Сообщаем человеку, что делать, вместо тихой глухоты.
         */
        private fun postNoMicNotification(context: Context) {
            try {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (manager != null && manager.getNotificationChannel(ALERT_CHANNEL) == null) {
                    manager.createNotificationChannel(
                        NotificationChannel(
                            ALERT_CHANNEL,
                            "Роуз не слышит",
                            NotificationManager.IMPORTANCE_LOW,
                        ),
                    )
                }
                val open = PendingIntent.getActivity(
                    context,
                    1,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                val notification = NotificationCompat.Builder(context, ALERT_CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("Роуз не слышит")
                    .setContentText("Android не дал микрофон в фоне. Открой приложение, чтобы включить слух.")
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .setSilent(true)
                    .build()
                NotificationManagerCompat.from(context).notify(ALERT_ID, notification)
            } catch (_: Throwable) {
                // Уведомление не критично: приложение всё равно поднимется при открытии.
            }
        }

        fun start(context: Context) {
            if (!VoiceFiles.kwsInstalled(context)) return
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, WakeWordService::class.java),
                )
            } catch (e: Throwable) {
                CrashLog.write("wake", "start failed: $e")
                postNoMicNotification(context)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }

        /** Отпустить микрофон: человек говорит в чате или Rose озвучивает ответ. */
        fun pauseMic(context: Context) {
            if (!alive) return
            try {
                context.startService(
                    Intent(context, WakeWordService::class.java).setAction(ACTION_PAUSE),
                )
            } catch (_: Throwable) {
                // Из фона система может не дать доставить команду, это не критично.
            }
        }

        /** Вернуть микрофон детектору после разговора. */
        fun resumeMic(context: Context) {
            if (!alive) return
            try {
                context.startService(
                    Intent(context, WakeWordService::class.java).setAction(ACTION_RESUME),
                )
            } catch (_: Throwable) {
            }
        }

        fun startIfEnabled(context: Context) {
            if (SettingsStore(context).load().wakeEnabled) start(context)
        }
    }
}
