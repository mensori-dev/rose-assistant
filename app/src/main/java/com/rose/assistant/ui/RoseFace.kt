package com.rose.assistant.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.rose.assistant.R
import java.util.Locale

/**
 * Нарезка из арта Rose. Одна картинка на эмоцию, чтобы лицо в приложении
 * было настоящим, а не нарисованным кодом.
 */
object RoseFace {

    fun drawable(emotion: AvatarEmotion): Int = when (emotion) {
        AvatarEmotion.NEUTRAL -> R.drawable.rose_face_neutral
        AvatarEmotion.LISTENING -> R.drawable.rose_eye
        AvatarEmotion.THINKING -> R.drawable.rose_face_profile
        AvatarEmotion.TALKING -> R.drawable.rose_face_neutral
        AvatarEmotion.HAPPY -> R.drawable.rose_face_happy
        AvatarEmotion.ANGRY -> R.drawable.rose_face_angry
        AvatarEmotion.SAD -> R.drawable.rose_face_sad
    }

    private val cache = HashMap<Int, Bitmap>()

    /** Настроение по последнему ответу: без модели и без лишних запросов. */
    fun emotionOf(text: String): AvatarEmotion {
        val value = text.lowercase(Locale.ROOT)
        return when {
            HAPPY.any { value.contains(it) } -> AvatarEmotion.HAPPY
            SAD.any { value.contains(it) } -> AvatarEmotion.SAD
            ANGRY.any { value.contains(it) } -> AvatarEmotion.ANGRY
            else -> AvatarEmotion.NEUTRAL
        }
    }

    private val HAPPY = listOf("рад", "смеш", "класс", "супер", "ура", "люблю", "хорошо")
    private val SAD = listOf("груст", "жаль", "плохо", "не получилось", "ошиб", "не нашла")
    private val ANGRY = listOf("бесит", "злюсь", "ненавиж", "достал", "надоел")

    fun bitmap(context: Context, emotion: AvatarEmotion): Bitmap? = synchronized(cache) {
        val res = drawable(emotion)
        cache[res]?.let { return it }
        val decoded = BitmapFactory.decodeResource(context.resources, res) ?: return null
        cache[res] = decoded
        decoded
    }
}
