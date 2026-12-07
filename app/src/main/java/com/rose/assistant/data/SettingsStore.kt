package com.rose.assistant.data

import android.content.Context
import android.content.SharedPreferences

data class RoseSettings(
    val apiUrl: String = "https://opencode.ai/inference/go/openai/v1",
    val apiKey: String = "",
    val model: String = "deepseek-v4.1-flash",
    val personality: String = DEFAULT_PERSONALITY,
    val voiceName: String = "",
    val speechRate: Float = 1.0f,
    val voiceMode: String = VOICE_SYSTEM,
    val readIncoming: Boolean = false,
    val readDigest: Boolean = false,
    val wakeEnabled: Boolean = false,
    /** Своё распознавание речи на телефоне: без Google и его писков. */
    val offlineAsr: Boolean = true,
) {
    val isConfigured: Boolean
        get() = apiUrl.isNotBlank() && model.isNotBlank()
}

const val VOICE_SYSTEM = "system"
const val VOICE_PIPER = "piper"

const val DEFAULT_PERSONALITY: String =
    "Ты Rose, мой личный ассистент. Говоришь по-русски, живо и по-человечески, " +
        "с лёгким характером: можешь пошутить, но без клоунады. Отвечай коротко, " +
        "в одно-три предложения, если не просят подробностей. Не говори, что ты ИИ " +
        "или языковая модель, не читай лекций, не используй канцелярит. Если не " +
        "расслышала или не поняла вопрос, попроси повторить одной короткой фразой."

class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("rose", Context.MODE_PRIVATE)

    fun load(): RoseSettings {
        forceSystemVoiceOnce()
        return RoseSettings(
            apiUrl = prefs.getString(KEY_API_URL, "") ?: "",
            apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
            model = prefs.getString(KEY_MODEL, "") ?: "",
            personality = prefs.getString(KEY_PERSONALITY, null) ?: DEFAULT_PERSONALITY,
            voiceName = prefs.getString(KEY_VOICE, "") ?: "",
            speechRate = prefs.getFloat(KEY_RATE, 1.0f),
            voiceMode = prefs.getString(KEY_VOICE_MODE, VOICE_SYSTEM) ?: VOICE_SYSTEM,
            readIncoming = prefs.getBoolean(KEY_READ_INCOMING, false),
            readDigest = prefs.getBoolean(KEY_READ_DIGEST, false),
            wakeEnabled = prefs.getBoolean(KEY_WAKE, false),
            offlineAsr = prefs.getBoolean(KEY_OFFLINE_ASR, true),
        )
    }

    /**
     * 07.12: первый синтез живого голоса роняет процесс (нативный краш
     * sherpa-onnx 2.0.3). До починки один раз переводим всё на системный
     * голос, чтобы Rose не убивала приложение каждым ответом.
     */
    private fun forceSystemVoiceOnce() {
        if (prefs.getBoolean(KEY_VOICE_SYSTEM_FORCED, false)) return
        prefs.edit()
            .putString(KEY_VOICE_MODE, VOICE_SYSTEM)
            .putBoolean(KEY_VOICE_SYSTEM_FORCED, true)
            .apply()
    }

    fun save(settings: RoseSettings) {
        prefs.edit()
            .putString(KEY_API_URL, settings.apiUrl)
            .putString(KEY_API_KEY, settings.apiKey)
            .putString(KEY_MODEL, settings.model)
            .putString(KEY_PERSONALITY, settings.personality)
            .putString(KEY_VOICE, settings.voiceName)
            .putFloat(KEY_RATE, settings.speechRate)
            .putString(KEY_VOICE_MODE, settings.voiceMode)
            .putBoolean(KEY_READ_INCOMING, settings.readIncoming)
            .putBoolean(KEY_READ_DIGEST, settings.readDigest)
            .putBoolean(KEY_WAKE, settings.wakeEnabled)
            .putBoolean(KEY_OFFLINE_ASR, settings.offlineAsr)
            .apply()
    }

    private companion object {
        const val KEY_API_URL = "api_url"
        const val KEY_API_KEY = "api_key"
        const val KEY_MODEL = "model"
        const val KEY_PERSONALITY = "personality"
        const val KEY_VOICE = "voice"
        const val KEY_RATE = "speech_rate"
        const val KEY_VOICE_MODE = "voice_mode"
        const val KEY_READ_INCOMING = "read_incoming"
        const val KEY_READ_DIGEST = "read_digest"
        const val KEY_WAKE = "wake_enabled"
        const val KEY_OFFLINE_ASR = "offline_asr"
        const val KEY_VOICE_SYSTEM_FORCED = "voice_system_forced"
    }
}
