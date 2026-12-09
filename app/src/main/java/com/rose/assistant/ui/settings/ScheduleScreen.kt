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
import com.rose.assistant.RoseViewModel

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
        SectionTitle("Расписание ЧКТ")
        Text(
            text = "Rose читает тот же schedule.json, что и бот расписания. Пара " +
                "напоминаний остаётся у бота, а здесь она просто знает, что у тебя " +
                "сегодня и завтра.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            modifier = Modifier.padding(start = 8.dp, bottom = 10.dp),
        )

        SwitchLine(
            label = "Знать моё расписание",
            checked = settings.scheduleEnabled,
            onChange = vm::setScheduleEnabled,
        )

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = group,
            onValueChange = {
                group = it
                vm.setScheduleGroup(it)
            },
            label = { Text("Группа, например Ю-11") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            Button(onClick = { vm.refreshSchedule(force = true) }) {
                Text("Обновить")
            }
        }

        if (vm.scheduleLoading) {
            Text(
                text = "Скачиваю расписание…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, top = 4.dp),
            )
        }
        vm.scheduleError?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 8.dp, top = 4.dp),
            )
        }

        if (groups.isNotEmpty()) {
            SectionTitle("Группы из файла")
            val visible = groups.filter { group.isBlank() || it.contains(group, ignoreCase = true) }
            visible.take(40).forEach { name ->
                VoiceRow(
                    label = name,
                    selected = name.equals(settings.scheduleGroup, ignoreCase = true),
                    onSelect = {
                        group = name
                        vm.setScheduleGroup(name)
                    },
                )
            }
            if (visible.size > 40) {
                Text(
                    text = "И ещё ${visible.size - 40}. Уточни название, чтобы сузить список.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, top = 4.dp),
                )
            }
        }

        if (settings.scheduleEnabled) {
            SectionTitle("Что она скажет")
            SwitchLine(
                label = "Говорить о парах утром и вечером",
                checked = settings.scheduleTalk,
                onChange = vm::setScheduleTalk,
            )
            val today = vm.scheduleTodayLine()
            val tomorrow = vm.scheduleTomorrowLine()
            Text(
                text = today ?: "На сегодня данных пока нет. Нажми «Обновить».",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 8.dp, top = 6.dp),
            )
            Text(
                text = tomorrow ?: "На завтра данных пока нет.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, top = 4.dp),
            )
            Text(
                text = "Спроси голосом: «что сегодня», «что завтра», " +
                    "«когда первая пара», «что сейчас».",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.padding(start = 8.dp, top = 10.dp),
            )
        }
    }
}
