package com.rose.assistant.voice

import android.content.Context
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.VOICE_PIPER
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Единая точка озвучки: живой Piper, если выбран и скачан, иначе системный TTS.
 */
object Voice {

    private var system: Speaker? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var generation = 0
    @Volatile private var onDone: (() -> Unit)? = null

    fun speak(
        context: Context,
        settings: RoseSettings,
        text: String,
        done: (() -> Unit)? = null,
    ) {
        if (text.isBlank()) {
            done?.invoke()
            return
        }
        val current = ++generation
        onDone = done

        if (settings.voiceMode == VOICE_PIPER && VoiceFiles.piperInstalled(context)) {
            val appContext = context.applicationContext
            PiperEngine.stop()
            scope.launch {
                PiperEngine.speak(appContext, text, settings.speechRate) {
                    if (current == generation) onDone?.invoke()
                }
            }
            return
        }

        val speaker = system ?: Speaker(context.applicationContext).also { system = it }
        speaker.onDone = {
            if (current == generation) onDone?.invoke()
        }
        speaker.setVoiceName(settings.voiceName)
        speaker.setRate(settings.speechRate)
        speaker.speak(text)
    }

    fun stop() {
        generation++
        onDone = null
        system?.stop()
        PiperEngine.stop()
    }
}
