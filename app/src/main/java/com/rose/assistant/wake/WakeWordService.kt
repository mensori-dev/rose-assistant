package com.rose.assistant.wake

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.rose.assistant.MainActivity
import com.rose.assistant.R
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.voice.VoiceFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

/**
 * Слушает слово «Роуз» в фоне и открывает чат, чтобы можно было сразу говорить.
 * Детектор работает на телефоне, аудио никуда не уходит.
 */
class WakeWordService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var running = false
    @Volatile private var lastTriggerAt = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        if (!running) {
            running = true
            scope.launch { listen() }
        }
        return START_STICKY
    }

    private fun startForegroundCompat() {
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
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } catch (e: Exception) {
            stopSelf()
        }
    }

    private fun listen() {
        if (!VoiceFiles.kwsInstalled(this)) {
            stopSelf()
            return
        }
        val modelDir = VoiceFiles.kwsDir(this)
        val keywords = File(filesDir, "wake-keywords.txt")
        keywords.writeText("\u2581RO SE\n", Charsets.UTF_8)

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
            keywordsScore = 1.0f,
            keywordsThreshold = 0.15f,
            numTrailingBlanks = 1,
        )

        val spotter = try {
            KeywordSpotter(config = config)
        } catch (e: Exception) {
            stopSelf()
            return
        }

        val minBuffer = AudioRecord.getMinBufferSize(
            16000,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(3200)

        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            16000,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuffer * 2,
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            spotter.release()
            stopSelf()
            return
        }

        record.startRecording()
        val stream = spotter.createStream("")
        val buffer = ShortArray(1600)
        try {
            while (running) {
                val count = record.read(buffer, 0, buffer.size)
                if (count <= 0) continue
                val samples = FloatArray(count) { buffer[it] / 32768f }
                stream.acceptWaveform(samples, 16000)
                while (spotter.isReady(stream)) {
                    spotter.decode(stream)
                    val result = spotter.getResult(stream)
                    if (result.keyword.isNotEmpty()) {
                        spotter.reset(stream)
                        val now = System.currentTimeMillis()
                        if (now - lastTriggerAt > 2500) {
                            lastTriggerAt = now
                            onWake()
                        }
                        break
                    }
                }
            }
        } catch (e: Exception) {
            // Тихо: служба не должна падать.
        } finally {
            running = false
            try {
                record.stop()
            } catch (_: Exception) {
            }
            record.release()
            stream.release()
            spotter.release()
        }
    }

    private fun onWake() {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 60)
            tone.startTone(ToneGenerator.TONE_PROP_ACK, 120)
            tone.release()
        } catch (_: Exception) {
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
        } catch (_: Exception) {
            // Если система не дала открыть окно, человек всё равно увидит уведомление службы.
        }
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val EXTRA_WAKE = "wake"

        private const val CHANNEL = "rose_wake"
        private const val NOTIFICATION_ID = 7311

        fun start(context: Context) {
            if (!VoiceFiles.kwsInstalled(context)) return
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, WakeWordService::class.java),
                )
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }

        fun startIfEnabled(context: Context) {
            if (SettingsStore(context).load().wakeEnabled) start(context)
        }
    }
}
