package com.rose.assistant.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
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

@Composable
fun RoseBloom(status: RoseStatus, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "rose")

    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (status) {
                    RoseStatus.THINKING -> 5000
                    RoseStatus.SPEAKING -> 9000
                    else -> 32000
                },
                easing = LinearEasing,
            ),
        ),
        label = "spin",
    )

    val breath by transition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breath",
    )

    val ripple by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1700, easing = LinearEasing),
        ),
        label = "ripple",
    )

    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension / 2f

        if (status == RoseStatus.LISTENING) {
            drawCircle(
                color = Color(0xFFE86A8A).copy(alpha = (1f - ripple) * 0.28f),
                radius = radius * (0.45f + 0.55f * ripple),
                center = center,
            )
        }

        withTransform({
            scale(breath, breath, center)
            rotate(spin, center)
        }) {
            drawRoseLayer(
                center = center,
                radius = radius,
                petals = 7,
                layerScale = 1f,
                inner = Color(0xFFF290AC),
                outer = Color(0xFFB9537A),
                alpha = 0.9f,
            )
            drawRoseLayer(
                center = center,
                radius = radius,
                petals = 5,
                layerScale = 0.62f,
                inner = Color(0xFFE97C9B),
                outer = Color(0xFF9E3D5C),
                alpha = 0.95f,
            )
            drawCircle(color = Color(0xFFB64E6E), radius = radius * 0.16f, center = center)
            drawCircle(color = Color(0xFFF7C3CF), radius = radius * 0.08f, center = center)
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
