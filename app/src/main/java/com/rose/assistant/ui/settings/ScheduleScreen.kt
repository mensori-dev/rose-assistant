package com.rose.assistant.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import com.rose.assistant.RoseViewModel
import com.rose.assistant.ui.components.PrimaryButton
import com.rose.assistant.ui.components.RowDivider
import com.rose.assistant.ui.components.RowItem
import com.rose.assistant.ui.components.SectionCard
import com.rose.assistant.ui.components.SwitchRow

/**
 * Расписание ЧКТ: та же публичная ссылка, что у телеграм-бота. Группа хранится
 * на телефоне, поэтому бот и его токен тут не нужны.
 */
@Composable
fun ScheduleScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val settings = vm.settings
    var group by remember { mutableStateOf(settings.scheduleGroup) }
    val groups = vm.scheduleGroups()

    LaunchedEffect(Unit) {
        if (vm.scheduleSnapshot == null) vm.refreshSchedule(force = false)
    }

    SectionScaffold(title = "Расписание", onBack = onBack) {
        Text(
            text = "Rose читает тот же schedule.json, что и бот расписания. Здесь она " +
                "просто знает, что у тебя сегодня и завтра.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )

        SectionTitle("Группа")
        SectionCard {
            SwitchRow(
                title = "Знать моё расписание",
                checked = settings.scheduleEnabled,
                onChange = vm::setScheduleEnabled,
                icon = Icons.Filled.CalendarMonth,
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = group,
            onValueChange = {
                group = it
                vm.setScheduleGroup(it)
            },
            label = { Text("Например Ю-11") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        PrimaryButton(text = "Обновить", onClick = { vm.refreshSchedule(force = true) })

        if (vm.scheduleLoading) {
            Text(
                text = "Скачиваю расписание…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
            )
        }
        vm.scheduleError?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
            )
        }

        if (groups.isNotEmpty()) {
            SectionTitle("Группы из файла")
            val visible = groups.filter { group.isBlank() || it.contains(group, ignoreCase = true) }
            SectionCard {
                visible.take(40).forEachIndexed { index, name ->
                    if (index > 0) RowDivider()
                    RowItem(
                        title = name,
                        onClick = {
                            group = name
                            vm.setScheduleGroup(name)
                        },
                        showChevron = false,
                        trailing = if (name.equals(settings.scheduleGroup, ignoreCase = true)) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
            }
            if (visible.size > 40) {
                Text(
                    text = "И ещё ${visible.size - 40}. Уточни название, чтобы сузить список.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                )
            }
        }

        if (settings.scheduleEnabled) {
            SectionTitle("Что она скажет")
            SectionCard {
                SwitchRow(
                    title = "Говорить о парах утром и вечером",
                    checked = settings.scheduleTalk,
                    onChange = vm::setScheduleTalk,
                    icon = Icons.Filled.Notifications,
                )
                RowDivider()
                RowItem(
                    title = "Сегодня",
                    caption = vm.scheduleTodayLine() ?: "Данных нет, нажми «Обновить»",
                    showChevron = false,
                )
                RowDivider()
                RowItem(
                    title = "Завтра",
                    caption = vm.scheduleTomorrowLine() ?: "Данных нет",
                    showChevron = false,
                )
            }
            Text(
                text = "Спроси голосом: «что сегодня», «что завтра», " +
                    "«когда первая пара», «что сейчас».",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(start = 4.dp, top = 10.dp),
            )
        }
    }
}
