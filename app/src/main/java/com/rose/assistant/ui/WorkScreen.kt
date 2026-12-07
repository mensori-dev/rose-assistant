package com.rose.assistant.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rose.assistant.data.local.SalesCounts
import com.rose.assistant.ui.theme.RoseBlood
import com.rose.assistant.ui.theme.RoseBloodDeep

@Composable
fun WorkScreen(
    counts: SalesCounts,
    onOpenLeads: () -> Unit,
    onOpenBatch: () -> Unit,
    onOpenReports: () -> Unit,
    onBack: () -> Unit,
) {
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Назад",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "Работа",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                letterSpacing = 4.sp,
            )
        }

        Text(
            text = "Обход и отчёты. Это функции Rose, они не мешают диалогу.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.padding(start = 16.dp, top = 2.dp, bottom = 18.dp),
        )

        WorkCard(
            title = "Лиды",
            caption = "свободно ${counts.free} · ответили ${counts.replied}",
            icon = Icons.Filled.Person,
            onClick = onOpenLeads,
            appeared = appeared,
            delayMillis = 0,
        )

        Spacer(Modifier.height(12.dp))

        WorkCard(
            title = "Партии",
            caption = "сегодня отправлено ${counts.sentToday}",
            icon = Icons.AutoMirrored.Filled.Send,
            onClick = onOpenBatch,
            appeared = appeared,
            delayMillis = 80,
        )

        Spacer(Modifier.height(12.dp))

        WorkCard(
            title = "Отчёты",
            caption = "ждут твоего решения ${counts.pendingApprovals}",
            icon = Icons.Filled.Assessment,
            onClick = onOpenReports,
            appeared = appeared,
            delayMillis = 160,
        )

        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun WorkCard(
    title: String,
    caption: String,
    icon: ImageVector,
    onClick: () -> Unit,
    appeared: Boolean,
    delayMillis: Int,
) {
    AnimatedVisibility(
        visible = appeared,
        enter = fadeIn(
            tween(durationMillis = 300, delayMillis = delayMillis, easing = FastOutSlowInEasing),
        ) + slideInVertically(
            tween(durationMillis = 300, delayMillis = delayMillis, easing = FastOutSlowInEasing),
        ) { it / 4 },
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .clickable(onClick = onClick),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    RoseBlood.copy(alpha = 0.20f),
                                    RoseBloodDeep.copy(alpha = 0.10f),
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = RoseBlood,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    )
                }
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                )
            }
        }
    }
}
