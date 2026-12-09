package com.rose.assistant.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/** Настроение лица: от него зависят глаза, брови и рот. */
enum class AvatarEmotion {
    NEUTRAL,
    LISTENING,
    THINKING,
    TALKING,
    HAPPY,
    ANGRY,
    SAD,
}

/**
 * Лицо Rose из арта: круглый медальон с мягким переходом между эмоциями.
 * Когда она слушает, показывает крупный глаз, когда думает — профиль.
 * Дышит в простое и светится по краю, когда говорит.
 */
class AvatarView(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val clip = Path()

    private var emotion = AvatarEmotion.NEUTRAL
    private var previous = AvatarEmotion.NEUTRAL
    private var transitionStart = 0L
    private var level = 0f
    private var animate = true

    init {
        contentDescription = "Rose"
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun setState(newEmotion: AvatarEmotion, newLevel: Float, animate: Boolean = true) {
        val clamped = newLevel.coerceIn(0f, 1f)
        val changed = emotion != newEmotion
        if (!changed && abs(level - clamped) < 0.02f && this.animate == animate) return
        if (changed) {
            previous = emotion
            emotion = newEmotion
            transitionStart = SystemClock.uptimeMillis()
        }
        level = clamped
        this.animate = animate
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0f) return

        val cx = width / 2f
        val cy = height / 2f
        val now = SystemClock.uptimeMillis()
        val seconds = now / 1000f
        val breathe = if (animate) sin(seconds * 2.1f) * 0.012f else 0f
        val voice = if (level > 0.02f) level * 0.035f else 0f
        val scale = 1f + breathe + voice

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(scale, scale)
        canvas.translate(-cx, -cy)

        clip.reset()
        clip.addCircle(cx, cy, size * 0.5f, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)

        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            cx,
            cy - size * 0.10f,
            size * 0.62f,
            intArrayOf(0xFF3C0C17.toInt(), 0xFF1A070D.toInt(), 0xFF0A0407.toInt()),
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, size * 0.5f, paint)
        paint.shader = null

        val progress = ((now - transitionStart) / 320f).coerceIn(0f, 1f)
        val ease = progress * progress * (3f - 2f * progress)
        if (progress < 1f && previous != emotion) {
            drawFace(canvas, previous, cx, cy, size, 1f - ease)
            drawFace(canvas, emotion, cx, cy, size, ease)
        } else {
            drawFace(canvas, emotion, cx, cy, size, 1f)
        }

        if (level > 0.02f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = size * (0.012f + 0.030f * level)
            paint.color = Color.argb((40 + 90 * level).toInt(), 226, 74, 100)
            canvas.drawCircle(cx, cy, size * 0.48f, paint)
        }

        canvas.restore()
        canvas.restore()

        if (animate || progress < 1f) {
            postInvalidateDelayed(if (progress < 1f) 30 else 60)
        }
    }

    private fun drawFace(
        canvas: Canvas,
        face: AvatarEmotion,
        cx: Float,
        cy: Float,
        size: Float,
        alpha: Float,
    ) {
        val bitmap = RoseFace.bitmap(context, face) ?: return
        bitmapPaint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        val side = min(bitmap.width, bitmap.height)
        val left = (bitmap.width - side) / 2
        val top = (bitmap.height - side) / 2
        val src = Rect(left, top, left + side, top + side)
        val dst = RectF(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
        canvas.drawBitmap(bitmap, src, dst, bitmapPaint)
    }
}
