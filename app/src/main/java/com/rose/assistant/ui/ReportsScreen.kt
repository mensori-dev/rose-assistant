package com.rose.assistant.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.rose.assistant.SalesViewModel
import com.rose.assistant.data.local.Approval
import com.rose.assistant.data.local.FollowUp
import com.rose.assistant.data.local.JournalRow
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReportsScreen(vm: SalesViewModel, onBack: () -> Unit = {}) {
    val journalLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        uri?.let { vm.exportJournalTo(it) }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF17171A))
                                .clickable(onClick = onBack),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Назад",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
            Text(
                text = "Отчёты",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
            )
        }

        if (vm.banner != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            ) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        text = vm.banner.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                    )
                    TextButton(onClick = vm::dismissBanner) { Text("Ок") }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item { PermissionsCard() }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    StatCard("всего", vm.counts.total.toString(), Modifier.weight(1f))
                    StatCard("свободно", vm.counts.free.toString(), Modifier.weight(1f))
                    StatCard("ответили", vm.counts.replied.toString(), Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    StatCard("ждут тебя", vm.counts.pendingApprovals.toString(), Modifier.weight(1f))
                    StatCard("сегодня отпр.", vm.counts.sentToday.toString(), Modifier.weight(1f))
                    StatCard("сегодня отв.", vm.counts.repliesToday.toString(), Modifier.weight(1f))
                }
            }

            item {
                SectionLabel("Ждут решения: ${vm.approvals.size}")
            }
            if (vm.approvals.isEmpty()) {
                item { EmptyLine("Пока нечего утверждать. Сюда попадут ответы с ценами и сроками.") }
            } else {
                items(vm.approvals, key = { "a${it.id}" }) { approval ->
                    ApprovalCard(
                        approval = approval,
                        onOpen = { vm.approve(approval) },
                        onSkip = { vm.dismissApproval(approval) },
                    )
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Второй заход сам",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "В 18:30 соберу до пяти черновиков молчунам. " +
                                    "Сама не отправляю: сначала твоё «да».",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            )
                        }
                        Switch(
                            checked = vm.followUpAuto,
                            onCheckedChange = vm::updateFollowUpAuto,
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Пора второй заход: ${vm.followUps.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        letterSpacing = 1.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = vm::generateFollowUpsNow) { Text("Собрать сейчас") }
                }
            }
            if (vm.followUps.isEmpty()) {
                item { EmptyLine("Молчунов пока нет. Второй заход появится через три дня после первого письма.") }
            } else {
                items(vm.followUps, key = { "f${it.lead.id}" }) { followUp ->
                    FollowUpCard(
                        followUp = followUp,
                        onOpen = { vm.openChatWith(followUp.lead.phone, "") },
                        onDone = { vm.followUpDone(followUp.lead) },
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Журнал отправок · сегодня ${vm.journal.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        letterSpacing = 1.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { journalLauncher.launch(journalFileName()) }) {
                        Text("Выгрузить txt")
                    }
                }
            }
            if (vm.journal.isEmpty()) {
                item {
                    EmptyLine(
                        "Сегодня ещё никому не писали. Сюда попадает каждое ушедшее " +
                            "сообщение: из партий, автоответы и ручные отправки.",
                    )
                }
            } else {
                items(vm.journal) { row ->
                    JournalCard(row)
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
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
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
        letterSpacing = 1.sp,
    )
}

@Composable
private fun EmptyLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

@Composable
private fun ApprovalCard(approval: Approval, onOpen: () -> Unit, onSkip: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = approval.leadName,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (approval.reason.isNotBlank()) {
                Text(
                    text = approval.reason,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFFB74D),
                )
            }
            Text(
                text = approval.draft,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onOpen) { Text("Открыть чат") }
                TextButton(onClick = onSkip) { Text("Пропустить") }
            }
        }
    }
}

@Composable
private fun FollowUpCard(followUp: FollowUp, onOpen: () -> Unit, onDone: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = followUp.lead.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "с ${formatDay(followUp.dueAt)} · ${followUp.lead.phone.orEmpty()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column {
                TextButton(onClick = onOpen) { Text("Открыть") }
                TextButton(onClick = onDone) { Text("Написали") }
            }
        }
    }
}

private fun formatDay(millis: Long): String =
    SimpleDateFormat("dd.MM", Locale.forLanguageTag("ru")).format(Date(millis))

@Composable
private fun JournalCard(row: JournalRow) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    text = row.leadName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formatTime(row.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (row.text.isNotBlank()) {
                Text(
                    text = row.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun formatTime(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.forLanguageTag("ru")).format(Date(millis))

private fun journalFileName(): String =
    "contacted-" + SimpleDateFormat("yyyy-MM-dd", Locale.forLanguageTag("ru")).format(Date()) + ".txt"

@Composable
private fun PermissionsCard() {
    val context = LocalContext.current
    val notifications = NotificationManagerCompat.from(context).areNotificationsEnabled()
    val listenerEnabled = NotificationManagerCompat.getEnabledListenerPackages(context)
        .contains(context.packageName)
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val exactAlarms = Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()
    val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val battery = power.isIgnoringBatteryOptimizations(context.packageName)

    val allGood = notifications && listenerEnabled && exactAlarms && battery
    if (allGood) return

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "Что нужно разрешить",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
            PermissionRow(
                label = "Уведомления",
                granted = notifications,
                onOpen = {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                },
            )
            PermissionRow(
                label = "Доступ к уведомлениям мессенджеров",
                granted = listenerEnabled,
                onOpen = {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                },
            )
            PermissionRow(
                label = "Точные будильники",
                granted = exactAlarms,
                onOpen = {
                    if (Build.VERSION.SDK_INT >= 31) {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:${context.packageName}"),
                            ),
                        )
                    }
                },
            )
            PermissionRow(
                label = "Работа в фоне без ограничений",
                granted = battery,
                onOpen = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                },
            )
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, onOpen: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (granted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (granted) {
            Text(
                text = "есть",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF9CCC8F),
            )
        } else {
            TextButton(onClick = onOpen) { Text("Открыть") }
        }
    }
}
