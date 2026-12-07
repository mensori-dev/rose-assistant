package com.rose.assistant.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import kotlin.math.abs
import kotlin.math.min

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
 * Лицо Rose: тёмный готический портрет в алых тонах. Рисуется кодом, поэтому
 * не тянет за собой картинки и умеет моргать, говорить губами и менять эмоцию.
 * Когда появится нормальный арт, этот View можно заменить на картинку.
 */
class AvatarView(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var emotion = AvatarEmotion.NEUTRAL
    private var level = 0f
    private var animate = true

    init {
        contentDescription = "Rose"
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun setState(newEmotion: AvatarEmotion, newLevel: Float, animate: Boolean = true) {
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
        val cx = width / 2f
        val cy = height / 2f
        val s = size

        drawBackground(canvas, cx, cy, s)

        val clip = Path().apply { addCircle(cx, cy, s * 0.5f, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)

        drawShoulders(canvas, cx, cy, s)
        drawHairBack(canvas, cx, cy, s)
        drawFace(canvas, cx, cy, s)
        drawBangs(canvas, cx, cy, s)
        drawRose(canvas, cx - s * 0.19f, cy - s * 0.19f, s * 0.11f)
        drawCross(canvas, cx + s * 0.19f, cy + s * 0.11f, s * 0.05f)
        drawFeatures(canvas, cx, cy, s)

        canvas.restore()
        if (animate && isAttachedToWindow) postInvalidateDelayed(90)
    }

    private fun drawBackground(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            cx,
            cy - s * 0.12f,
            s * 0.62f,
            intArrayOf(0xFF2B101B.toInt(), 0xFF120A0E.toInt(), 0xFF070405.toInt()),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, s * 0.5f, paint)
        paint.shader = null
    }

    private fun drawShoulders(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        paint.style = Paint.Style.FILL
        paint.color = 0xFF0B0608.toInt()
        canvas.drawOval(cx - s * 0.36f, cy + s * 0.30f, cx + s * 0.36f, cy + s * 0.76f, paint)
        // Кружево на плече.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.012f
        paint.color = 0xFF3B1420.toInt()
        var x = cx - s * 0.30f
        while (x < cx + s * 0.30f) {
            canvas.drawCircle(x, cy + s * 0.40f, s * 0.025f, paint)
            x += s * 0.05f
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawHairBack(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        val hair = Path().apply {
            moveTo(cx - s * 0.34f, cy + s * 0.46f)
            cubicTo(
                cx - s * 0.42f, cy - s * 0.08f,
                cx - s * 0.30f, cy - s * 0.44f, cx, cy - s * 0.45f,
            )
            cubicTo(
                cx + s * 0.32f, cy - s * 0.44f,
                cx + s * 0.42f, cy - s * 0.06f, cx + s * 0.34f, cy + s * 0.46f,
            )
            lineTo(cx + s * 0.22f, cy + s * 0.48f)
            cubicTo(
                cx + s * 0.30f, cy + s * 0.04f,
                cx + s * 0.25f, cy - s * 0.25f, cx, cy - s * 0.28f,
            )
            cubicTo(
                cx - s * 0.25f, cy - s * 0.25f,
                cx - s * 0.31f, cy + s * 0.04f, cx - s * 0.22f, cy + s * 0.48f,
            )
            close()
        }
        paint.style = Paint.Style.FILL
        paint.color = 0xFF150B10.toInt()
        canvas.drawPath(hair, paint)

        // Блик на волосах.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.018f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0xFF5A1B2B.toInt()
        val shine = Path().apply {
            moveTo(cx - s * 0.24f, cy - s * 0.24f)
            cubicTo(
                cx - s * 0.18f, cy - s * 0.38f,
                cx + s * 0.12f, cy - s * 0.38f, cx + s * 0.24f, cy - s * 0.24f,
            )
        }
        canvas.drawPath(shine, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawFace(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        paint.style = Paint.Style.FILL
        paint.color = 0xFFD7C1C7.toInt()
        canvas.drawRect(cx - s * 0.065f, cy + s * 0.17f, cx + s * 0.065f, cy + s * 0.34f, paint)

        paint.color = 0xFFE9D6DB.toInt()
        canvas.drawOval(
            cx - s * 0.185f, cy - s * 0.27f,
            cx + s * 0.185f, cy + s * 0.235f, paint,
        )
        // Тень у подбородка и скул.
        paint.color = 0x1A5A1020
        canvas.drawOval(
            cx - s * 0.16f, cy + s * 0.10f,
            cx + s * 0.16f, cy + s * 0.25f, paint,
        )
    }

    private fun drawBangs(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        paint.style = Paint.Style.FILL
        paint.color = 0xFF1A0E14.toInt()
        val bangs = Path().apply {
            moveTo(cx - s * 0.21f, cy - s * 0.20f)
            cubicTo(
                cx - s * 0.13f, cy - s * 0.35f,
                cx + s * 0.04f, cy - s * 0.33f, cx + s * 0.12f, cy - s * 0.23f,
            )
            cubicTo(
                cx + s * 0.03f, cy - s * 0.17f,
                cx - s * 0.05f, cy - s * 0.21f, cx - s * 0.08f, cy - s * 0.10f,
            )
            cubicTo(
                cx - s * 0.13f, cy - s * 0.21f,
                cx - s * 0.18f, cy - s * 0.21f, cx - s * 0.21f, cy - s * 0.20f,
            )
            close()
        }
        canvas.drawPath(bangs, paint)

        // Пряди по бокам лица.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.045f
        paint.strokeCap = Paint.Cap.ROUND
        val left = Path().apply {
            moveTo(cx - s * 0.24f, cy - s * 0.18f)
            cubicTo(
                cx - s * 0.30f, cy + s * 0.04f,
                cx - s * 0.27f, cy + s * 0.22f, cx - s * 0.22f, cy + s * 0.34f,
            )
        }
        canvas.drawPath(left, paint)
        val right = Path().apply {
            moveTo(cx + s * 0.24f, cy - s * 0.18f)
            cubicTo(
                cx + s * 0.29f, cy + s * 0.02f,
                cx + s * 0.27f, cy + s * 0.20f, cx + s * 0.22f, cy + s * 0.33f,
            )
        }
        canvas.drawPath(right, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawFeatures(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        val blink = if (animate) blinkAmount() else 0f
        val eyeY = cy - s * 0.035f
        val eyeDx = s * 0.085f
        val eyeW = s * 0.075f
        val eyeH = if (emotion == AvatarEmotion.LISTENING) s * 0.055f else s * 0.046f
        val happy = emotion == AvatarEmotion.HAPPY
        val angry = emotion == AvatarEmotion.ANGRY
        val sad = emotion == AvatarEmotion.SAD

        drawBrows(canvas, cx, eyeY, eyeDx, s, angry, sad)

        if (happy) {
            drawHappyEye(canvas, cx - eyeDx, eyeY, eyeW, s)
            drawHappyEye(canvas, cx + eyeDx, eyeY, eyeW, s)
        } else {
            drawEye(canvas, cx - eyeDx, eyeY, eyeW, eyeH, blink)
            drawEye(canvas, cx + eyeDx, eyeY, eyeW, eyeH, blink)
        }

        // Нос.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.012f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0xFFB98C97.toInt()
        val nose = Path().apply {
            moveTo(cx - s * 0.005f, cy + s * 0.055f)
            quadTo(cx + s * 0.015f, cy + s * 0.075f, cx - s * 0.005f, cy + s * 0.082f)
        }
        canvas.drawPath(nose, paint)
        paint.style = Paint.Style.FILL

        drawMouth(canvas, cx, cy + s * 0.135f, s, happy, sad)

        if (sad) {
            paint.color = 0xCC9BD8FF.toInt()
            val path = Path().apply {
                moveTo(cx - s * 0.11f, cy + s * 0.045f)
                quadTo(cx - s * 0.125f, cy + s * 0.075f, cx - s * 0.10f, cy + s * 0.095f)
                quadTo(cx - s * 0.095f, cy + s * 0.07f, cx - s * 0.11f, cy + s * 0.045f)
            }
            canvas.drawPath(path, paint)
        }
    }

    private fun drawBrows(
        canvas: Canvas,
        cx: Float,
        eyeY: Float,
        eyeDx: Float,
        s: Float,
        angry: Boolean,
        sad: Boolean,
    ) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.016f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0xFF2A0F18.toInt()
        val browY = eyeY - s * 0.075f
        val tilt = when {
            angry -> s * 0.028f
            sad -> -s * 0.024f
            else -> s * 0.006f
        }
        val left = Path().apply {
            moveTo(cx - eyeDx - s * 0.045f, browY + tilt)
            quadTo(cx - eyeDx, browY - s * 0.012f, cx - eyeDx + s * 0.045f, browY)
        }
        val right = Path().apply {
            moveTo(cx + eyeDx - s * 0.045f, browY)
            quadTo(cx + eyeDx, browY - s * 0.012f, cx + eyeDx + s * 0.045f, browY + tilt)
        }
        canvas.drawPath(left, paint)
        canvas.drawPath(right, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawEye(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        width: Float,
        height: Float,
        blink: Float,
    ) {
        if (blink > 0.75f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = width * 0.13f
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = 0xFF3B1420.toInt()
            canvas.drawLine(cx - width * 0.5f, cy, cx + width * 0.5f, cy, paint)
            paint.style = Paint.Style.FILL
            return
        }
        val h = height * (1f - blink)
        val eye = Path().apply {
            moveTo(cx - width * 0.5f, cy)
            quadTo(cx, cy - h, cx + width * 0.5f, cy)
            quadTo(cx, cy + h * 0.62f, cx - width * 0.5f, cy)
            close()
        }
        paint.style = Paint.Style.FILL
        paint.color = 0xFFF4E4E7.toInt()
        canvas.drawPath(eye, paint)

        // Радужка и зрачок.
        paint.color = 0xFFB01432.toInt()
        canvas.drawCircle(cx, cy, h * 0.55f, paint)
        paint.color = 0xFF2A0207.toInt()
        canvas.drawCircle(cx, cy, h * 0.26f, paint)
        paint.color = 0xFFFFE9EE.toInt()
        canvas.drawCircle(cx - h * 0.18f, cy - h * 0.18f, h * 0.16f, paint)

        // Верхняя стрелка.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width * 0.14f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0xFF2A0A12.toInt()
        val lid = Path().apply {
            moveTo(cx - width * 0.55f, cy + h * 0.05f)
            quadTo(cx, cy - h * 1.15f, cx + width * 0.55f, cy - h * 0.05f)
        }
        canvas.drawPath(lid, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawHappyEye(canvas: Canvas, cx: Float, cy: Float, width: Float, s: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.014f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0xFF3B1420.toInt()
        val path = Path().apply {
            moveTo(cx - width * 0.5f, cy + s * 0.01f)
            quadTo(cx, cy - s * 0.045f, cx + width * 0.5f, cy + s * 0.01f)
        }
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawMouth(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        s: Float,
        happy: Boolean,
        sad: Boolean,
    ) {
        val open = emotion == AvatarEmotion.TALKING || level > 0.08f
        paint.style = Paint.Style.FILL
        if (open) {
            val h = s * (0.022f + 0.06f * level)
            val w = s * 0.085f
            paint.color = 0xFF4A0611.toInt()
            canvas.drawOval(cx - w, cy - h, cx + w, cy + h, paint)
            paint.color = 0xFF240106.toInt()
            canvas.drawOval(cx - w * 0.72f, cy - h * 0.55f, cx + w * 0.72f, cy + h * 0.65f, paint)
            paint.color = 0xFFD8A7AF.toInt()
            canvas.drawRect(cx - w * 0.60f, cy - h * 0.72f, cx + w * 0.60f, cy - h * 0.38f, paint)
            return
        }

        val lift = when {
            happy -> -s * 0.014f
            sad -> s * 0.016f
            else -> 0f
        }
        paint.color = 0xFF8C1026.toInt()
        val upper = Path().apply {
            moveTo(cx - s * 0.055f, cy)
            quadTo(cx - s * 0.020f, cy - s * 0.022f, cx, cy - s * 0.010f + lift)
            quadTo(cx + s * 0.020f, cy - s * 0.022f, cx + s * 0.055f, cy)
            quadTo(cx, cy + s * 0.006f, cx - s * 0.055f, cy)
            close()
        }
        canvas.drawPath(upper, paint)
        paint.color = 0xFFB01A38.toInt()
        val lower = Path().apply {
            moveTo(cx - s * 0.050f, cy + s * 0.002f)
            quadTo(cx, cy + s * 0.030f + lift, cx + s * 0.050f, cy + s * 0.002f)
            quadTo(cx, cy + s * 0.012f, cx - s * 0.050f, cy + s * 0.002f)
            close()
        }
        canvas.drawPath(lower, paint)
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

    private fun drawCross(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * 0.20f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0xFFCEB6C0.toInt()
        canvas.drawLine(cx, cy - size, cx, cy + size, paint)
        canvas.drawLine(cx - size * 0.55f, cy - size * 0.35f, cx + size * 0.55f, cy - size * 0.35f, paint)
        paint.style = Paint.Style.FILL
        paint.color = 0xFFB01432.toInt()
        canvas.drawCircle(cx, cy - size * 0.35f, size * 0.16f, paint)
    }

    /** Моргание раз в 4 секунды: короткое, чтобы не выглядело механическим. */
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
