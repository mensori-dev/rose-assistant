package com.rose.assistant.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rose.assistant.RoseViewModel
import com.rose.assistant.ui.components.PrimaryButton
import com.rose.assistant.ui.components.RowDivider
import com.rose.assistant.ui.components.RowItem
import com.rose.assistant.ui.components.SectionCard
import com.rose.assistant.ui.components.SwitchRow

@Composable
fun RemindersScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val settings = vm.settings
    val reminders = remember(vm.reminderRevision) { vm.reminders() }

    SectionScaffold(title = "Напоминания", onBack = onBack) {
        Text(
            text = "Ставятся обычной фразой, без заученных команд. Придут уведомлением " +
                "и голосом, даже когда Rose закрыта.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )

        SectionTitle("Голос")
        SectionCard {
            SwitchRow(
                title = "Проговаривать голосом",
                checked = settings.readReminders,
                onChange = { enabled -> vm.updateSettings { it.copy(readReminders = enabled) } },
                icon = Icons.Filled.Notifications,
            )
        }

        SectionTitle("Сейчас")
        if (reminders.isEmpty()) {
            SectionCard {
                Text(
                    text = "Пока тихо. Скажи «напомни» и время, и появится здесь.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                )
            }
        } else {
            SectionCard {
                reminders.forEachIndexed { index, reminder ->
                    if (index > 0) RowDivider()
                    RowItem(
                        title = reminder.text,
                        caption = vm.reminderLabel(reminder),
                        showChevron = false,
                        trailing = {
                            TextButton(
                                onClick = { vm.deleteReminder(reminder.id) },
                                colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            ) { Text("×") }
                        },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            PrimaryButton(text = "Убрать все", onClick = vm::deleteAllReminders)
        }

        Spacer(Modifier.height(32.dp))
    }
}
