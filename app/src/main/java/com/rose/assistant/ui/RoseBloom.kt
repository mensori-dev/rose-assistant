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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
 */
@Composable
fun RoseBloom(status: RoseStatus, modifier: Modifier = Modifier) {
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
    val ripple = if (status == RoseStatus.LISTENING) (clock * 3f) % 1f else -1f

    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension / 2f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFD01F3C).copy(alpha = 0.22f), Color.Transparent),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )

        if (ripple >= 0f) {
            drawCircle(
                color = Color(0xFFFF5C74).copy(alpha = (1f - ripple) * 0.30f),
                radius = radius * (0.45f + 0.55f * ripple),
                center = center,
            )
            drawCircle(
                color = Color(0xFFFF5C74).copy(alpha = (1f - ripple) * 0.12f),
                radius = radius * (0.30f + 0.40f * ripple),
                center = center,
            )
        }

        withTransform({
            scale(breath, breath, center)
            rotate(angle + wobble, center)
        }) {
            drawRoseLayer(
                center = center,
                radius = radius,
                petals = 7,
                layerScale = 1f,
                inner = Color(0xFFFF6A7E),
                outer = Color(0xFFB31230),
                alpha = 0.92f,
            )
            drawRoseLayer(
                center = center,
                radius = radius,
                petals = 5,
                layerScale = 0.62f,
                inner = Color(0xFFFF4E66),
                outer = Color(0xFF7E0C1E),
                alpha = 0.96f,
            )
            drawCircle(color = Color(0xFFE01F3F), radius = radius * 0.16f, center = center)
            drawCircle(color = Color(0xFFFFC2C9), radius = radius * 0.08f, center = center)
        }
    }
}

private fun DrawScope.drawRoseLayer(
    center: Offset,
    radius: Float,
    petals: Int,
    layerScale: Float,
    inner: Color,
    outer: Color,
    alpha: Float,
) {
    for (index in 0 until petals) {
        rotate(degrees = 360f / petals * index, pivot = center) {
            val r = radius * layerScale
            val petal = Path().apply {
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
            drawPath(
                path = petal,
                brush = Brush.radialGradient(
                    colors = listOf(inner, outer),
                    center = center,
                    radius = r * 1.2f,
                ),
                alpha = alpha,
            )
        }
    }
}
