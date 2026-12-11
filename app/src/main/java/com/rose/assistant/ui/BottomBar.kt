package com.rose.assistant.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rose.assistant.RoseStatus
import com.rose.assistant.ui.theme.RoseBlood
import com.rose.assistant.ui.theme.RoseBloodDeep
import com.rose.assistant.ui.theme.RoseBloodSoft

enum class RoseTab { CHAT, WORK, SCENARIOS, MORE }

private val BAR_HEIGHT = 58.dp
private val MIC_SIZE = 44.dp

/**
 * Нижняя панель: плавающая капсула с тонкой рамкой, как в приложении, которое
 * нам нравится. Голос сидит в центре, в зоне большого пальца: белый круг, пока
 * она спит, и рубин, когда слушает или говорит.
 */
@Composable
fun RoseBar(
    current: RoseTab,
    status: RoseStatus,
    level: Float,
    onSelect: (RoseTab) -> Unit,
    onWake: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(BAR_HEIGHT)
                .clip(RoundedCornerShape(BAR_HEIGHT / 2))
                .background(Color(0xFF0C0C0E))
                .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(BAR_HEIGHT / 2))
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            BarItem(RoseTab.CHAT, "Чат", Icons.Filled.ChatBubble, current, Modifier.weight(1f), onSelect)
            BarItem(RoseTab.WORK, "Работа", Icons.Filled.Work, current, Modifier.weight(1f), onSelect)
            WakeButton(
                status = status,
                level = level,
                onClick = onWake,
                modifier = Modifier.weight(1.1f),
            )
            BarItem(
                RoseTab.SCENARIOS,
                "Сценарии",
                Icons.Filled.Autorenew,
                current,
                Modifier.weight(1f),
                onSelect,
            )
            BarItem(RoseTab.MORE, "Ещё", Icons.Filled.MoreHoriz, current, Modifier.weight(1f), onSelect)
        }
    }
}

@Composable
private fun BarItem(
    tab: RoseTab,
    label: String,
    icon: ImageVector,
    current: RoseTab,
    modifier: Modifier = Modifier,
    onSelect: (RoseTab) -> Unit,
) {
    val active = tab == current
    val haptics = LocalHapticFeedback.current
    val tint = if (active) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(BAR_HEIGHT)
            .clickable {
                if (!active) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onSelect(tab)
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(21.dp),
        )
        Spacer(Modifier.size(3.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            color = tint,
            maxLines = 1,
        )
        // Рубиновая точка: единственный цвет в панели, и тот у неё.
        Box(
            modifier = Modifier
                .padding(top = 3.dp)
                .size(3.dp)
                .clip(CircleShape)
                .background(if (active) RoseBlood else Color.Transparent),
        )
        Spacer(Modifier.weight(1f))
    }
}

/** Центр панели: голос. Пока она спит, круг белый. Проснулась — рубин. */
@Composable
private fun WakeButton(
    status: RoseStatus,
    level: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    val alive = status != RoseStatus.IDLE
    val power = level.coerceIn(0f, 1f)

    val pulse by rememberInfiniteTransition(label = "wake").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (alive) 700 else 1800,
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "wakePulse",
    )

    val scale = when {
        pressed -> 0.93f
        alive -> 1f + 0.04f * power + 0.02f * pulse
        else -> 1f
    }
    val background = if (alive) {
        Brush.linearGradient(listOf(RoseBlood, RoseBloodDeep))
    } else {
        Brush.linearGradient(listOf(Color(0xFFF5F5F7), Color(0xFFEDEDF0)))
    }
    val iconTint = if (alive) Color(0xFFFFF1F3) else Color(0xFF111114)

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .scale(scale)
                .size(MIC_SIZE)
                .clip(CircleShape)
                .background(background)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onClick()
                    },
                )
                .semantics { contentDescription = "Слушать Rose" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Mic,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(21.dp),
            )
        }
        if (alive) {
            // Рубиновый ободок дышит в такт речи, но не превращается в лампочку.
            Box(
                modifier = Modifier
                    .size(MIC_SIZE)
                    .scale(1f + 0.06f * pulse)
                    .clip(CircleShape)
                    .border(
                        width = 1.dp,
                        color = RoseBloodSoft.copy(alpha = 0.35f * (1f - pulse) + 0.15f),
                        shape = CircleShape,
                    ),
            )
        }
    }
}
