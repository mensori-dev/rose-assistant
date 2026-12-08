package com.rose.assistant.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rose.assistant.RoseViewModel
import com.rose.assistant.SalesViewModel
import com.rose.assistant.ui.theme.RoseBlood
import com.rose.assistant.ui.theme.RoseBloodDeep
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * «Сегодня» вместо хаба «Работа»: один экран отвечает на вопрос «что у меня
 * сейчас», а переходы на лидов, партии и отчёты остаются ниже.
 */
@Composable
fun TodayScreen(
    vm: RoseViewModel,
    sales: SalesViewModel,
    onOpenLeads: () -> Unit,
    onOpenBatch: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenReminders: () -> Unit,
    onBack: () -> Unit,
) {
    val counts = sales.counts
    val notes = remember(vm.noteRevision) { vm.openNotes() }
    val reminders = remember(vm.reminderRevision) { vm.reminders() }
    val now = Calendar.getInstance()
    val greeting = when (now.get(Calendar.HOUR_OF_DAY)) {
        in 0..11 -> "Доброе утро"
        in 12..17 -> "Добрый день"
        else -> "Добрый вечер"
    }
    val date = SimpleDateFormat("d MMMM, EEEE", Locale.forLanguageTag("ru")).format(Date())
    val followUpNames = sales.followUps.take(4).joinToString(", ") { it.lead.name }
    val firstApproval = sales.approvals.firstOrNull()
    val firstJournal = sales.journal.firstOrNull()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Назад",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = date.replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                DayStat("свободно", counts.free.toString(), Modifier.weight(1f))
                DayStat("ответили", counts.replied.toString(), Modifier.weight(1f))
                DayStat("ушло", counts.sentToday.toString(), Modifier.weight(1f))
            }
        }

        item {
            val ready = sales.batchIsToday && sales.items.isNotEmpty()
            DayCard(
                title = if (ready) "Партия на сегодня" else "Партия не собрана",
                caption = when {
                    ready -> "${sales.items.size} сообщений · отправлено ${sales.batchSent}"
                    sales.generating -> "Собираю сообщения…"
                    counts.free > 0 -> "Свободных ${counts.free}. Соберу семь сообщений."
                    else -> "Свободных лидов нет. Импортируй базу или добавь вручную."
                },
                icon = Icons.AutoMirrored.Filled.Send,
                onClick = onOpenBatch,
                actionLabel = if (ready || counts.free == 0) null else "Собрать",
                actionEnabled = !sales.generating,
                onAction = sales::generateBatch,
            )
        }

        if (firstApproval != null) {
            item {
                DayCard(
                    title = "Ждут решения: ${sales.approvals.size}",
                    caption = "${firstApproval.leadName}: ${firstApproval.draft}",
                    icon = Icons.Filled.Assessment,
                    onClick = onOpenReports,
                    actionLabel = "Открыть",
                    onAction = onOpenReports,
                )
            }
        }

        if (sales.followUps.isNotEmpty()) {
            item {
                DayCard(
                    title = "Пора второй заход: ${sales.followUps.size}",
                    caption = followUpNames,
                    icon = Icons.AutoMirrored.Filled.Send,
                    onClick = onOpenReports,
                )
            }
        }

        if (reminders.isNotEmpty()) {
            item {
                val preview = reminders.take(2).joinToString("; ") {
                    "${it.label()}: ${it.text}"
                }
                DayCard(
                    title = "Напоминания: ${reminders.size}",
                    caption = preview,
                    icon = Icons.Filled.Notifications,
                    onClick = onOpenReminders,
                )
            }
        }

        item {
            DayCard(
                title = "Заметки: ${notes.size}",
                caption = if (notes.isEmpty()) {
                    "Пусто. Скажи «запиши: …» или добавь здесь."
                } else {
                    notes.take(2).joinToString("; ") { it.text }
                },
                icon = Icons.Filled.Edit,
                onClick = onOpenNotes,
            )
        }

        item {
            DayCard(
                title = "Ушло сегодня: ${counts.sentToday}",
                caption = buildString {
                    append("Ответили: ${counts.repliesToday}")
                    if (firstJournal != null) append(" · последний: ${firstJournal.leadName}")
                },
                icon = Icons.Filled.Person,
                onClick = onOpenReports,
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuickLink("Лиды · ${counts.free}", onOpenLeads, Modifier.weight(1f))
                QuickLink("Партии", onOpenBatch, Modifier.weight(1f))
                QuickLink("Отчёты", onOpenReports, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DayStat(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DayCard(
    title: String,
    caption: String,
    icon: ImageVector,
    onClick: () -> Unit,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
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
                    modifier = Modifier.size(21.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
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
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction, enabled = actionEnabled) { Text(actionLabel) }
            } else {
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                )
            }
        }
    }
}

@Composable
private fun QuickLink(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            letterSpacing = 0.5.sp,
        )
    }
}
