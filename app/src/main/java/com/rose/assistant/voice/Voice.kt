package com.rose.assistant.voice

import android.content.Context
import com.rose.assistant.CrashLog
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.VOICE_SYSTEM
import com.rose.assistant.wake.WakeWordService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Единая точка озвучки: живой Piper, если выбран и скачан, иначе системный TTS.
 * На время речи детектор слова «Роуз» отпускает микрофон, чтобы не слышать
 * сам себя, и забирает обратно после.
 */
object Voice {

    private var system: Speaker? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var generation = 0
    @Volatile private var onDone: (() -> Unit)? = null
    @Volatile private var lastContext: Context? = null

    fun speak(
        context: Context,
        settings: RoseSettings,
        text: String,
        done: (() -> Unit)? = null,
        onPiperError: ((String) -> Unit)? = null,
    ) {
        if (text.isBlank()) {
            done?.invoke()
            return
        }
        val current = ++generation
        onDone = done
        lastContext = context.applicationContext
        WakeWordService.pauseMic(context)

        if (settings.voiceMode != VOICE_SYSTEM &&
            VoiceFiles.installedFor(context, settings.voiceMode) &&
            !PiperEngine.TEMPORARILY_DISABLED
        ) {
            val appContext = context.applicationContext
            val voice = PiperVoice.of(settings.voiceMode)
            PiperEngine.stop()
            scope.launch {
                val error = PiperEngine.speak(
                    context = appContext,
                    text = text,
                    rate = settings.speechRate,
                    pitch = settings.speechPitch,
                    voice = voice,
                ) {
                    if (current == generation) {
                        WakeWordService.resumeMic(appContext)
                        onDone?.invoke()
                    }
                }
                if (error != null && current == generation) {
                    // Живой голос не завёлся: говорим системным и объясняем почему.
                    CrashLog.write("voice", "piper failed, fallback to system: $error")
                    onPiperError?.invoke(error)
                    speakWithSystem(appContext, settings, text, current)
                }
            }
            return
        }

        speakWithSystem(context, settings, text, current)
    }

    private fun speakWithSystem(
        context: Context,
        settings: RoseSettings,
        text: String,
        current: Int,
    ) {
        val appContext = context.applicationContext
        val speaker = system ?: Speaker(appContext).also { system = it }
        speaker.onDone = {
            if (current == generation) {
                WakeWordService.resumeMic(appContext)
                onDone?.invoke()
            }
        }
        speaker.setVoiceName(settings.voiceName)
        speaker.setRate(settings.speechRate)
        speaker.setPitch(settings.speechPitch)
        speaker.speak(text)
    }

    fun stop() {
        generation++
        onDone = null
        system?.stop()
        PiperEngine.stop()
        lastContext?.let { WakeWordService.resumeMic(it) }
    }

    /**
     * Прогреть живой голос в фоне: модель грузится с диска не в момент
     * первого ответа, а пока Rose ещё молчит. Тихо и без последствий.
     */
    fun preload(context: Context, settings: RoseSettings) {
        if (settings.voiceMode == VOICE_SYSTEM) return
        if (PiperEngine.TEMPORARILY_DISABLED) return
        if (!VoiceFiles.installedFor(context, settings.voiceMode)) return
        PiperEngine.preload(context.applicationContext, PiperVoice.of(settings.voiceMode))
    }
}
