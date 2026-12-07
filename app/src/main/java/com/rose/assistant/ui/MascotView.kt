package com.rose.assistant.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import com.rose.assistant.data.ISLAND_MINIMAL
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * Маскот островка. Лимитоед это маленький красно-чёрный жук с розой на панцире:
 * он жуёт полоску лимита, когда Rose думает, спит в простое и шевелит усами,
 * когда говорит. Минимал — строгий значок без анимации лица.
 */
class MascotView(context: Context, private val style: String) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var emotion = AvatarEmotion.NEUTRAL
    private var level = 0f
    private var animate = true

    init {
        contentDescription = "Rose"
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun setState(newEmotion: AvatarEmotion, newLevel: Float, animate: Boolean) {
        val clamped = newLevel.coerceIn(0f, 1f)
        if (emotion == newEmotion && abs(level - clamped) < 0.02f && this.animate == animate) return
        emotion = newEmotion
        level = clamped
        this.animate = animate
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0f) return
        if (style == ISLAND_MINIMAL) {
            drawMinimal(canvas, width / 2f, height / 2f, size)
        } else {
            drawBug(canvas, width / 2f, height / 2f, size)
        }
        if (animate && isAttachedToWindow) postInvalidateDelayed(80)
    }

    private fun drawBug(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        val t = System.currentTimeMillis() / 1000f
        val breathe = if (animate) sin(t * 2.2f) * s * 0.012f else 0f
        val y = cy + breathe * 0.5f

        // Лапки.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.022f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0xFF3B1620.toInt()
        for (side in listOf(-1f, 1f)) {
            for (index in 0 until 3) {
                val startX = cx + side * s * 0.18f
                val startY = y + (index - 1) * s * 0.10f
                val endX = cx + side * (s * 0.34f + index * s * 0.02f)
                val endY = startY + s * 0.08f
                canvas.drawLine(startX, startY, endX, endY, paint)
            }
        }

        // Усики.
        paint.color = 0xFF2A0D15.toInt()
        paint.strokeWidth = s * 0.018f
        val wave = if (animate) sin(t * 5f) * s * 0.02f else 0f
        canvas.drawLine(cx - s * 0.08f, y - s * 0.18f, cx - s * 0.20f, y - s * 0.34f + wave, paint)
        canvas.drawLine(cx + s * 0.08f, y - s * 0.18f, cx + s * 0.20f, y - s * 0.34f - wave, paint)
        paint.style = Paint.Style.FILL
        paint.color = 0xFFE24A64.toInt()
        canvas.drawCircle(cx - s * 0.20f, y - s * 0.34f + wave, s * 0.025f, paint)
        canvas.drawCircle(cx + s * 0.20f, y - s * 0.34f - wave, s * 0.025f, paint)

        // Панцирь.
        paint.shader = RadialGradient(
            cx,
            y - s * 0.06f,
            s * 0.34f,
            intArrayOf(0xFF6A1020.toInt(), 0xFF2A0A12.toInt(), 0xFF12060A.toInt()),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawOval(
            cx - s * 0.30f, y - s * 0.14f,
            cx + s * 0.30f, y + s * 0.30f, paint,
        )
        paint.shader = null

        // Разрез панциря и роза.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.012f
        paint.color = 0xFF12060A.toInt()
        canvas.drawLine(cx, y - s * 0.12f, cx, y + s * 0.26f, paint)
        paint.style = Paint.Style.FILL
        drawRose(canvas, cx, y + s * 0.07f, s * 0.11f)

        // Голова.
        paint.color = 0xFF1A0A10.toInt()
        canvas.drawCircle(cx, y - s * 0.21f, s * 0.17f, paint)

        drawEyes(canvas, cx, y - s * 0.22f, s)
        drawMouth(canvas, cx, y - s * 0.12f, s)

        if (emotion == AvatarEmotion.THINKING) drawLimitBar(canvas, cx, y, s)
        if (emotion == AvatarEmotion.NEUTRAL && level < 0.02f) drawSleep(canvas, cx, y, s)
    }

    private fun drawEyes(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        val asleep = emotion == AvatarEmotion.NEUTRAL && level < 0.02f
        val happy = emotion == AvatarEmotion.HAPPY
        val blink = if (animate) blinkAmount() else 0f
        paint.style = Paint.Style.FILL
        for (side in listOf(-1f, 1f)) {
            val ex = cx + side * s * 0.075f
            if (asleep || happy || blink > 0.7f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = s * 0.018f
                paint.strokeCap = Paint.Cap.ROUND
                paint.color = 0xFFE8D6DB.toInt()
                val path = Path().apply {
                    moveTo(ex - s * 0.035f, cy)
                    quadTo(ex, cy - s * 0.028f, ex + s * 0.035f, cy)
                }
                canvas.drawPath(path, paint)
                paint.style = Paint.Style.FILL
            } else {
                paint.color = 0xFFF4E4E7.toInt()
                canvas.drawCircle(ex, cy, s * 0.045f, paint)
                paint.color = 0xFFC21F3A.toInt()
                canvas.drawCircle(ex + side * s * 0.008f, cy + s * 0.004f, s * 0.024f, paint)
                paint.color = 0xFF200306.toInt()
                canvas.drawCircle(ex + side * s * 0.008f, cy + s * 0.004f, s * 0.011f, paint)
            }
        }
    }

    private fun drawMouth(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        paint.style = Paint.Style.FILL
        if (emotion == AvatarEmotion.TALKING || level > 0.08f) {
            val h = s * (0.018f + 0.045f * level)
            paint.color = 0xFF6A0A18.toInt()
            canvas.drawOval(cx - s * 0.045f, cy - h, cx + s * 0.045f, cy + h, paint)
        } else {
            paint.color = 0xFFB01A38.toInt()
            canvas.drawOval(cx - s * 0.035f, cy - s * 0.010f, cx + s * 0.035f, cy + s * 0.010f, paint)
        }
    }

    private fun drawLimitBar(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        val bite = if (animate) (sin(System.currentTimeMillis() / 130.0).toFloat() + 1f) / 2f else 0.5f
        val left = cx + s * 0.18f
        val right = cx + s * 0.44f
        val top = cy - s * 0.02f
        val bottom = cy + s * 0.06f
        paint.color = 0xFF231317.toInt()
        canvas.drawRoundRect(RectF(left, top, right, bottom), s * 0.03f, s * 0.03f, paint)
        paint.color = 0xFFD01F3C.toInt()
        canvas.drawRoundRect(
            RectF(left + s * 0.01f, top + s * 0.01f, left + (right - left - s * 0.02f) * (1f - bite * 0.55f), bottom - s * 0.01f),
            s * 0.025f,
            s * 0.025f,
            paint,
        )
    }

    private fun drawSleep(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.012f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0x99E24A64.toInt()
        val zx = cx + s * 0.26f
        val zy = cy - s * 0.32f
        for (index in 0 until 2) {
            val size = s * (0.035f + index * 0.012f)
            val x = zx + index * s * 0.07f
            val y = zy - index * s * 0.07f
            canvas.drawLine(x, y, x + size, y, paint)
            canvas.drawLine(x + size, y, x, y + size, paint)
            canvas.drawLine(x, y + size, x + size, y + size, paint)
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawRose(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        paint.style = Paint.Style.FILL
        val petals = intArrayOf(
            0xFF7A0E22.toInt(),
            0xFF9E1230.toInt(),
            0xFFC21F3A.toInt(),
            0xFF8E1029.toInt(),
            0xFFB01432.toInt(),
        )
        for (index in 0 until 5) {
            val angle = Math.toRadians(index * 72.0 - 90.0)
            val px = cx + (Math.cos(angle) * r * 0.55).toFloat()
            val py = cy + (Math.sin(angle) * r * 0.55).toFloat()
            paint.color = petals[index]
            canvas.drawCircle(px, py, r * 0.52f, paint)
        }
        paint.color = 0xFF5C0716.toInt()
        canvas.drawCircle(cx, cy, r * 0.34f, paint)
        paint.color = 0xFFE24A64.toInt()
        canvas.drawCircle(cx - r * 0.10f, cy - r * 0.10f, r * 0.10f, paint)
    }

    private fun drawMinimal(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        paint.style = Paint.Style.FILL
        paint.color = 0xFF0D070A.toInt()
        canvas.drawRoundRect(
            RectF(cx - s * 0.36f, cy - s * 0.36f, cx + s * 0.36f, cy + s * 0.36f),
            s * 0.22f,
            s * 0.22f,
            paint,
        )
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.025f
        paint.color = 0xFF5A1A28.toInt()
        canvas.drawRoundRect(
            RectF(cx - s * 0.33f, cy - s * 0.33f, cx + s * 0.33f, cy + s * 0.33f),
            s * 0.20f,
            s * 0.20f,
            paint,
        )
        paint.style = Paint.Style.FILL
        paint.color = 0xFFE24A64.toInt()
        val blink = if (animate) blinkAmount() else 0f
        if (blink > 0.7f) {
            canvas.drawRect(cx - s * 0.17f, cy - s * 0.02f, cx + s * 0.17f, cy, paint)
        } else {
            canvas.drawRoundRect(
                RectF(cx - s * 0.18f, cy - s * 0.09f, cx - s * 0.05f, cy + s * 0.05f),
                s * 0.03f,
                s * 0.03f,
                paint,
            )
            canvas.drawRoundRect(
                RectF(cx + s * 0.05f, cy - s * 0.09f, cx + s * 0.18f, cy + s * 0.05f),
                s * 0.03f,
                s * 0.03f,
                paint,
            )
        }
        paint.color = 0xFF8E1029.toInt()
        canvas.drawCircle(cx, cy + s * 0.18f, s * 0.055f, paint)
        paint.color = 0xFFE24A64.toInt()
        canvas.drawCircle(cx - s * 0.015f, cy + s * 0.165f, s * 0.018f, paint)
    }

    private fun blinkAmount(): Float {
        val phase = (System.currentTimeMillis() % 4200L) / 4200f
        return when {
            phase < 0.86f -> 0f
            phase < 0.90f -> (phase - 0.86f) / 0.04f
            phase < 0.94f -> 1f - (phase - 0.90f) / 0.04f
            else -> 0f
        }
    }
}
