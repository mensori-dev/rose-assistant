package com.rose.assistant

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rose.assistant.api.ChatClient
import com.rose.assistant.api.ChatMessage
import com.rose.assistant.data.ChatRepository
import com.rose.assistant.data.ChatRow
import com.rose.assistant.data.DEFAULT_PERSONALITY
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.SalesRepository
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.voice.Speaker
import com.rose.assistant.voice.SpeechHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class RoseStatus { IDLE, LISTENING, THINKING, SPEAKING }

data class UiMessage(val id: Long, val fromUser: Boolean, val text: String)

class RoseViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SettingsStore(app)
    private val client = ChatClient()
    private val speaker = Speaker(app)
    private val chat = ChatRepository(app)
    private val goSessionId = "ses_rose_" + java.util.UUID.randomUUID().toString().replace("-", "")
    private val chatPrefs = app.getSharedPreferences("rose_chat", Application.MODE_PRIVATE)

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
        speaker.setRate(settings.speechRate)
        speaker.onDone = {
            partial = ""
            status = RoseStatus.IDLE
        }
        loadHistory()
    }

    private fun loadHistory() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val existing = chat.load()
                when {
                    existing.isEmpty() -> {
                        chat.insert(
                            fromUser = false,
                            text = "Привет. Я Rose. Пиши текстом или говори голосом, я рядом. " +
                                "Обход по базе и отчёты живут в разделе «Работа».",
                        )
                        chat.load()
                    }
                    maybePostDigest() -> chat.load()
                    else -> existing
                }
            }
            messages = loaded.map { UiMessage(it.id, it.fromUser, it.text) }
        }
    }

    /** Перечитать переписку: фоновые записи (партии, входящие) видны без перезапуска. */
    fun reloadChat() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { chat.load() }
            messages = loaded.map { UiMessage(it.id, it.fromUser, it.text) }
        }
    }

    /**
     * Утренняя сводка: один раз в день, после 9 утра, приходит сообщением в чат.
     * Считает только то, что уже есть в базе продаж.
     */
    private fun maybePostDigest(): Boolean {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (chatPrefs.getString(KEY_DIGEST_DAY, "") == today) return false
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour < 9) return false
        val counts = runCatching { SalesRepository(getApplication()).counts() }.getOrNull() ?: return false
        if (counts.total == 0) return false
        val text = if (hour < 12) {
            "Доброе утро. Сводка: свободных ${counts.free}, ответили ${counts.replied}, " +
                "ждут твоего решения ${counts.pendingApprovals}. Партию соберу в 9:30, " +
                "всё по обходу в разделе «Работа»."
        } else {
            "Сводка за день: свободных ${counts.free}, ответили ${counts.replied}, " +
                "ждут твоего решения ${counts.pendingApprovals}. Всё по обходу в разделе «Работа»."
        }
        chat.insert(fromUser = false, text = text)
        chatPrefs.edit().putString(KEY_DIGEST_DAY, today).apply()
        return true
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
            speechRate = new.speechRate.coerceIn(0.6f, 1.6f),
        )
        settings = clean
        store.save(clean)
        speaker.setVoiceName(clean.voiceName)
        speaker.setRate(clean.speechRate)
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

    /** Отправка текстом из поля ввода. */
    fun onSendText(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        if (status == RoseStatus.THINKING) {
            banner = "Я ещё думаю над предыдущим. Секунду."
            return
        }
        speaker.stop()
        partial = ""
        sendToRose(clean)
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
        sendToRose(text)
    }

    private fun sendToRose(text: String) {
        if (!settings.isConfigured) {
            banner = "Сначала заполни настройки: адрес API, ключ и модель."
            showSettings = true
            return
        }
        status = RoseStatus.THINKING
        viewModelScope.launch {
            val userRow = withContext(Dispatchers.IO) { chat.insert(fromUser = true, text = text) }
            appendMessage(userRow)
            try {
                val reply = client.complete(settings, conversation(), sessionId = goSessionId)
                val roseRow = withContext(Dispatchers.IO) { chat.insert(fromUser = false, text = reply) }
                appendMessage(roseRow)
                status = RoseStatus.SPEAKING
                speaker.speak(reply)
            } catch (e: Exception) {
                banner = e.message ?: "Не получилось получить ответ."
                status = RoseStatus.IDLE
            }
        }
    }

    /** Добавляет сообщение в ленту без дублей, если его уже подтянул reloadChat. */
    private fun appendMessage(row: ChatRow) {
        messages = messages.filterNot { it.id == row.id } + UiMessage(row.id, row.fromUser, row.text)
    }

    private fun conversation(): List<ChatMessage> =
        messages.takeLast(24).map { message ->
            ChatMessage(
                role = if (message.fromUser) "user" else "assistant",
                content = message.text,
            )
        }

    override fun onCleared() {
        speech.destroy()
        speaker.shutdown()
    }

    private companion object {
        const val KEY_DIGEST_DAY = "digest_day"
    }
}
