package com.rose.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rose.assistant.RoseStatus
import com.rose.assistant.ui.theme.RoseBlood
import com.rose.assistant.ui.theme.RoseBloodDeep
import com.rose.assistant.ui.theme.RoseBloodSoft

enum class RoseTab { CHAT, WORK, SCENARIOS, MORE }

/** Высота панели без учёта системного инсета: контент получает её от Scaffold. */
private val BAR_HEIGHT = 64.dp
private val CENTER_SIZE = 60.dp

/**
 * Нижняя панель: два таба, приподнятая кнопка голоса по центру и ещё два таба.
 * Фон полупрозрачный, чтобы сквозь него читался градиент приложения.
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
    Box(modifier = modifier.fillMaxWidth()) {
        Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .height(BAR_HEIGHT),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BarItem(RoseTab.CHAT, "Чат", Icons.Filled.ChatBubble, current, Modifier.weight(1f), onSelect)
                    BarItem(RoseTab.WORK, "Работа", Icons.Filled.Work, current, Modifier.weight(1f), onSelect)
                    Spacer(Modifier.weight(1f))
                    BarItem(
                        RoseTab.SCENARIOS,
                        "Обход",
                        Icons.Filled.Autorenew,
                        current,
                        Modifier.weight(1f),
                        onSelect,
                    )
                    BarItem(
                        RoseTab.MORE,
                        "Ещё",
                        Icons.Filled.MoreHoriz,
                        current,
                        Modifier.weight(1f),
                        onSelect,
                    )
                }
            }
        }

        WakeButton(
            status = status,
            level = level,
            onClick = onWake,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-14).dp),
        )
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
    Column(
        modifier = modifier
            .height(BAR_HEIGHT)
            .clickable { onSelect(tab) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) RoseBlood else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.size(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            letterSpacing = 0.4.sp,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            color = if (active) RoseBlood else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
    }
}

/** Центральная кнопка: то же, что слово «Роуз» — открыть чат и начать слушать. */
@Composable
private fun WakeButton(
    status: RoseStatus,
    level: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val listening = status == RoseStatus.LISTENING
    val power = level.coerceIn(0f, 1f)
    val borderAlpha = if (listening) 0.35f + 0.5f * power else 0.25f

    Box(
        modifier = modifier
            .size(CENTER_SIZE)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(RoseBlood, RoseBloodDeep)))
            .border(
                width = if (pressed) 2.dp else 1.dp,
                color = RoseBloodSoft.copy(alpha = borderAlpha),
                shape = CircleShape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        RoseBloom(
            status = status,
            level = level,
            modifier = Modifier.size(34.dp),
        )
    }
}
