package com.rose.assistant

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rose.assistant.api.ChatClient
import com.rose.assistant.api.ChatMessage
import com.rose.assistant.data.DEFAULT_PERSONALITY
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.voice.Speaker
import com.rose.assistant.voice.SpeechHelper
import kotlinx.coroutines.launch

enum class RoseStatus { IDLE, LISTENING, THINKING, SPEAKING }

data class UiMessage(val fromUser: Boolean, val text: String)

class RoseViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SettingsStore(app)
    private val client = ChatClient()
    private val speaker = Speaker(app)
    private val goSessionId = "ses_rose_" + java.util.UUID.randomUUID().toString().replace("-", "")

    var settings by mutableStateOf(store.load())
        private set

    var status by mutableStateOf(RoseStatus.IDLE)
        private set

    var messages by mutableStateOf<List<UiMessage>>(emptyList())
        private set

    var partial by mutableStateOf("")
        private set

    var banner by mutableStateOf<String?>(null)
        private set

    var showSettings by mutableStateOf(false)
        private set

    private val speech = SpeechHelper(
        context = app,
        onPartial = { partial = it },
        onResult = { onUserSaid(it) },
        onError = {
            banner = it
            partial = ""
            status = RoseStatus.IDLE
        },
        onFinished = {
            if (status == RoseStatus.LISTENING) {
                partial = ""
                status = RoseStatus.IDLE
            }
        },
    )

    init {
        speaker.setVoiceName(settings.voiceName)
        speaker.onDone = {
            partial = ""
            status = RoseStatus.IDLE
        }
    }

    fun openSettings() {
        showSettings = true
    }

    fun closeSettings() {
        showSettings = false
    }

    fun dismissBanner() {
        banner = null
    }

    fun permissionDenied() {
        banner = "Без доступа к микрофону я не услышу. Разреши его в настройках Android."
    }

    fun saveSettings(new: RoseSettings) {
        val clean = new.copy(
            apiUrl = new.apiUrl.trim(),
            apiKey = new.apiKey.trim(),
            model = new.model.trim(),
            personality = new.personality.ifBlank { DEFAULT_PERSONALITY },
        )
        settings = clean
        store.save(clean)
        speaker.setVoiceName(clean.voiceName)
    }

    fun onMicTap() {
        when (status) {
            RoseStatus.THINKING -> Unit
            RoseStatus.SPEAKING -> {
                speaker.stop()
                startListening()
            }
            RoseStatus.LISTENING -> speech.stop()
            RoseStatus.IDLE -> startListening()
        }
    }

    private fun startListening() {
        if (!settings.isConfigured) {
            banner = "Сначала заполни настройки: адрес API, ключ и модель."
            showSettings = true
            return
        }
        banner = null
        partial = ""
        status = RoseStatus.LISTENING
        speech.start()
    }

    private fun onUserSaid(text: String) {
        partial = ""
        messages = messages + UiMessage(fromUser = true, text = text)
        status = RoseStatus.THINKING
        viewModelScope.launch {
            try {
                val reply = client.complete(settings, conversation(), sessionId = goSessionId)
                messages = messages + UiMessage(fromUser = false, text = reply)
                status = RoseStatus.SPEAKING
                speaker.speak(reply)
            } catch (e: Exception) {
                banner = e.message ?: "Не получилось получить ответ."
                status = RoseStatus.IDLE
            }
        }
    }

    private fun conversation(): List<ChatMessage> =
        messages.map { message ->
            ChatMessage(
                role = if (message.fromUser) "user" else "assistant",
                content = message.text,
            )
        }

    override fun onCleared() {
        speech.destroy()
        speaker.shutdown()
    }
}
