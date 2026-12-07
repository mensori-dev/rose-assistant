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
) {
    val isConfigured: Boolean
        get() = apiUrl.isNotBlank() && model.isNotBlank()
}

const val DEFAULT_PERSONALITY: String =
    "Ты Rose, мой личный ассистент. Говоришь по-русски, живо и по-человечески, " +
        "с лёгким характером: можешь пошутить, но без клоунады. Отвечай коротко, " +
        "в одно-три предложения, если не просят подробностей. Не говори, что ты ИИ " +
        "или языковая модель, не читай лекций, не используй канцелярит. Если не " +
        "расслышала или не поняла вопрос, попроси повторить одной короткой фразой."

class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("rose", Context.MODE_PRIVATE)

    fun load(): RoseSettings = RoseSettings(
        apiUrl = prefs.getString(KEY_API_URL, "") ?: "",
        apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
        model = prefs.getString(KEY_MODEL, "") ?: "",
        personality = prefs.getString(KEY_PERSONALITY, null) ?: DEFAULT_PERSONALITY,
        voiceName = prefs.getString(KEY_VOICE, "") ?: "",
        speechRate = prefs.getFloat(KEY_RATE, 1.0f),
    )

    fun save(settings: RoseSettings) {
        prefs.edit()
            .putString(KEY_API_URL, settings.apiUrl)
            .putString(KEY_API_KEY, settings.apiKey)
            .putString(KEY_MODEL, settings.model)
            .putString(KEY_PERSONALITY, settings.personality)
            .putString(KEY_VOICE, settings.voiceName)
            .putFloat(KEY_RATE, settings.speechRate)
            .apply()
    }

    private companion object {
        const val KEY_API_URL = "api_url"
        const val KEY_API_KEY = "api_key"
        const val KEY_MODEL = "model"
        const val KEY_PERSONALITY = "personality"
        const val KEY_VOICE = "voice"
        const val KEY_RATE = "speech_rate"
    }
}
