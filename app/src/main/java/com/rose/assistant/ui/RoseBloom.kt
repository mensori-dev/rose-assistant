package com.rose.assistant.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import com.rose.assistant.RoseStatus
import kotlin.math.PI
import kotlin.math.sin

/**
 * Живая роза: один медленный таймер, из которого считаются поворот, дыхание,
 * покачивание и волны. Состояние меняет скорость и амплитуду, но не рвёт анимацию.
 * Лепестки строятся один раз на размер и переиспользуются между кадрами.
 */
@Composable
fun RoseBloom(status: RoseStatus, level: Float = 0f, modifier: Modifier = Modifier) {
    val clock by rememberInfiniteTransition(label = "rose").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 24000, easing = LinearEasing),
        ),
        label = "clock",
    )

    val speed by animateFloatAsState(
        targetValue = when (status) {
            RoseStatus.THINKING -> 3.4f
            RoseStatus.SPEAKING -> 2.2f
            RoseStatus.LISTENING -> 1.6f
            RoseStatus.IDLE -> 1f
        },
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "speed",
    )

    val amplitude by animateFloatAsState(
        targetValue = when (status) {
            RoseStatus.THINKING -> 0.055f
            RoseStatus.LISTENING -> 0.04f
            RoseStatus.SPEAKING -> 0.028f
            RoseStatus.IDLE -> 0.02f
        },
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "amplitude",
    )

    val twoPi = (2 * PI).toFloat()
    val angle = clock * 360f * 1.2f * speed
    val breath = 1f + amplitude * sin(clock * twoPi * 3f)
    val wobble = if (status == RoseStatus.SPEAKING) sin(clock * twoPi * 6f) * 1.8f else 0f
    val ripple = if (status == RoseStatus.LISTENING) (clock * 2.6f) % 1f else -1f
    val power = level.coerceIn(0f, 1f)

    val cache = remember { RoseCache() }

    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension / 2f
        if (cache.size != size) {
            cache.rebuild(center, radius, size)
        }

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFE94560).copy(alpha = 0.22f), Color.Transparent),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )

        if (ripple >= 0f) {
            // Громкость голоса подмешивается в волну: тихо — спокойно, громко — ярче.
            val loud = 0.35f + 0.65f * power
            drawCircle(
                color = Color(0xFFFFA8B8).copy(alpha = (1f - ripple) * 0.38f * loud),
                radius = radius * (0.42f + 0.58f * ripple * loud),
                center = center,
            )
            drawCircle(
                color = Color(0xFFFFA8B8).copy(alpha = (1f - ripple) * 0.16f * loud),
                radius = radius * (0.28f + 0.42f * ripple * loud),
                center = center,
            )
            // Тёплое свечение вокруг розы от живого голоса.
            drawCircle(
                color = Color(0xFFFFB9C6).copy(alpha = 0.16f * power),
                radius = radius * 0.98f,
                center = center,
            )
        }

        val outerPaths = cache.outerPaths
        val innerPaths = cache.innerPaths
        val outerBrush = cache.outerBrush
        val innerBrush = cache.innerBrush

        withTransform({
            scale(breath, breath, center)
            rotate(angle + wobble, center)
        }) {
            outerPaths.forEachIndexed { index, path ->
                rotate(degrees = 360f / 7 * index, pivot = center) {
                    drawPath(path, brush = outerBrush, alpha = 0.92f)
                }
            }
            innerPaths.forEachIndexed { index, path ->
                rotate(degrees = 360f / 5 * index, pivot = center) {
                    drawPath(path, brush = innerBrush, alpha = 0.96f)
                }
            }
            drawCircle(color = Color(0xFFE94560), radius = radius * 0.16f, center = center)
            drawCircle(color = Color(0xFFFFE3E8), radius = radius * 0.08f, center = center)
        }
    }
}

/** Кеш геометрии и кистей розы: пересобирается только при смене размера виджета. */
private class RoseCache {
    var size: Size? = null
    var outerPaths: List<Path> = emptyList()
    var innerPaths: List<Path> = emptyList()
    var outerBrush: Brush = SolidColor(Color.Transparent)
    var innerBrush: Brush = SolidColor(Color.Transparent)

    fun rebuild(center: Offset, radius: Float, size: Size) {
        this.size = size
        outerPaths = petalPaths(center, radius, 7, 1f)
        innerPaths = petalPaths(center, radius, 5, 0.62f)
        outerBrush = Brush.radialGradient(
            colors = listOf(Color(0xFFFF8FA0), Color(0xFFB02A40)),
            center = center,
            radius = radius * 1.2f,
        )
        innerBrush = Brush.radialGradient(
            colors = listOf(Color(0xFFE94560), Color(0xFF8C1F31)),
            center = center,
            radius = radius * 0.62f * 1.2f,
        )
    }
}

private fun petalPaths(center: Offset, radius: Float, petals: Int, layerScale: Float): List<Path> {
    val r = radius * layerScale
    return (0 until petals).map {
        Path().apply {
            moveTo(center.x, center.y - r * 0.18f)
            cubicTo(
                center.x + r * 0.58f, center.y - r * 0.90f,
                center.x + r * 0.66f, center.y + r * 0.08f,
                center.x, center.y + r * 0.60f,
            )
            cubicTo(
                center.x - r * 0.66f, center.y + r * 0.08f,
                center.x - r * 0.58f, center.y - r * 0.90f,
                center.x, center.y - r * 0.18f,
            )
            close()
        }
    }
}
