package com.rose.assistant.ui

import android.view.Choreographer
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Пружина в духе iOS: x'' = -k(x-1) - c*x'. Считаем кривую один раз,
 * храним таблицей и отдаём кадрам. Без библиотек и без
 * OvershootInterpolator, который «дёргает» на длинных дистанциях.
 */
class Spring(stiffness: Float = 220f, damping: Float = 0.82f) {

    private val table: FloatArray

    /** Сколько живёт пружина до полного успокоения, мс. */
    val durationMs: Long

    init {
        val k = stiffness.coerceAtLeast(20f)
        val c = 2f * damping.coerceIn(0.1f, 2f) * sqrt(k)
        var x = 0f
        var v = 0f
        val dt = 0.002f
        val values = ArrayList<Float>(400)
        values += 0f
        var t = 0f
        while (t < 3f) {
            val a = -k * (x - 1f) - c * v
            v += a * dt
            x += v * dt
            t += dt
            values += x
            if (t > 0.1f && abs(x - 1f) < 0.0015f && abs(v) < 0.02f) break
        }
        table = values.toFloatArray()
        durationMs = (values.size * dt * 1000f).toLong().coerceIn(90L, 1400L)
    }

    fun value(progress: Float): Float {
        if (progress <= 0f) return 0f
        if (progress >= 1f) return 1f
        val index = (progress * (table.size - 1)).toInt().coerceIn(0, table.lastIndex)
        return table[index]
    }
}

/**
 * Проигрывание пружины по кадрам Choreographer.
 *
 * ValueAnimator в службе поверх чужих окон оказался ненадёжным: кадры
 * могли не прийти, и пилюля оставалась с alpha 0. Здесь кадры идут
 * напрямую, а финальный кадр выставляется принудительно, поэтому
 * конечное состояние не зависит от того, как система решила крутить
 * анимации.
 */
class SpringAnim(
    private val spring: Spring = Spring(),
    private val durationScale: Float = 1f,
    private val onEnd: (() -> Unit)? = null,
    private val onFrame: (Float) -> Unit,
) {
    private var running = false
    private var startedAt = 0L

    private val callback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            if (startedAt == 0L) startedAt = frameTimeNanos
            val elapsedMs = (frameTimeNanos - startedAt) / 1_000_000f
            val duration = (spring.durationMs * durationScale).coerceAtLeast(60f)
            val progress = (elapsedMs / duration).coerceIn(0f, 1f)
            onFrame(spring.value(progress))
            if (progress >= 1f) {
                running = false
                onFrame(1f)
                onEnd?.invoke()
            } else {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    fun start() {
        if (running) return
        running = true
        startedAt = 0L
        onFrame(0f)
        Choreographer.getInstance().postFrameCallback(callback)
    }

    fun cancel() {
        if (!running) return
        running = false
        Choreographer.getInstance().removeFrameCallback(callback)
    }
}

/** Линейная интерполяция чисел: читать проще, чем lerp в каждом месте. */
fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * t
