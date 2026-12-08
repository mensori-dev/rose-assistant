package com.rose.assistant.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rose.assistant.RoseViewModel

@Composable
fun RemindersScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val settings = vm.settings

    SectionScaffold(title = "Напоминания", onBack = onBack) {
        SectionTitle("Напоминания")

        Text(
            text = "Скажи «напомни в 18:30 купить хлеб», «напомни через час …», " +
                "«каждый день в 8:00 …», «разбуди в 7:00» или «таймер на 10 минут». " +
                "Напоминание придёт уведомлением и голосом, даже когда Rose закрыта.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
        )
        SwitchLine(
            label = "Проговаривать голосом",
            checked = settings.readReminders,
            onChange = { enabled ->
                vm.updateSettings { it.copy(readReminders = enabled) }
            },
        )
        val reminders = remember(vm.reminderRevision) { vm.reminders() }
        if (reminders.isEmpty()) {
            Text(
                text = "Пока пусто.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.padding(start = 8.dp, top = 4.dp),
            )
        }
        reminders.forEach { reminder ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = reminder.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 8.dp, top = 6.dp),
                    )
                    Text(
                        text = vm.reminderLabel(reminder),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                        modifier = Modifier.padding(start = 8.dp, bottom = 2.dp),
                    )
                }
                TextButton(onClick = { vm.deleteReminder(reminder.id) }) { Text("×") }
            }
        }
        if (reminders.isNotEmpty()) {
            TextButton(onClick = vm::deleteAllReminders) { Text("Убрать все") }
        }

        Spacer(Modifier.height(32.dp))
    }
}
