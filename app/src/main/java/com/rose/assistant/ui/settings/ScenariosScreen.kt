package com.rose.assistant.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.rose.assistant.RoseViewModel
import com.rose.assistant.automation.InstalledApps
import com.rose.assistant.automation.Scenario
import com.rose.assistant.automation.ScenarioSchedule
import java.util.Locale

@Composable
fun ScenariosScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    var showWatchApps by remember { mutableStateOf(false) }

    SectionScaffold(title = "Сценарии", onBack = onBack) {
        SectionTitle("Сценарии")

        val scenarios = remember(vm.scenarioRevision) { vm.scenarios() }
        val business = scenarios.firstOrNull { it.type == "inbox" }
        if (business == null) {
            Text(
                text = "Деловой обход заведётся сам при следующем запуске Rose.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(start = 8.dp),
            )
        } else {
            Text(
                text = "Обход читает уведомления выбранных приложений и говорит, кто " +
                    "написал и кто ждёт ответа. Скажи «проверяй каждые 30 минут с 9 до 22» " +
                    "или «чек», если надо прямо сейчас.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Деловой обход",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = business.enabled,
                    onCheckedChange = { vm.setScenarioEnabled(business.id, it) },
                )
            }
            Text(
                text = "Интервал: ${business.intervalLabel()}, ${business.windowLabel()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(15, 30, 60, 120).forEach { minutes ->
                    val label = if (minutes % 60 == 0) "${minutes / 60} ч" else "$minutes мин"
                    PresetChip(if (business.intervalMinutes == minutes) "✓ $label" else label) {
                        vm.setScenarioSchedule(
                            business.id,
                            minutes,
                            business.windowStart,
                            business.windowEnd,
                        )
                    }
                }
            }

            var windowStart by remember(business.id, business.windowStart) {
                mutableStateOf(Scenario.formatMinutes(business.windowStart))
            }
            var windowEnd by remember(business.id, business.windowEnd) {
                mutableStateOf(Scenario.formatMinutes(business.windowEnd))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = windowStart,
                    onValueChange = { windowStart = it },
                    label = { Text("с") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(
                    value = windowEnd,
                    onValueChange = { windowEnd = it },
                    label = { Text("до") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        val start = ScenarioSchedule.parseClock(windowStart)
                        val end = ScenarioSchedule.parseClock(windowEnd)
                        if (start != null && end != null) {
                            vm.setScenarioSchedule(
                                business.id,
                                business.intervalMinutes,
                                start,
                                end,
                            )
                        }
                    },
                ) {
                    Text("Ок")
                }
            }
            Text(
                text = "Окно дня: ночью обход не шумит. 00:00 и 24:00 это круглосуточно.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Полный проход по экрану",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Открывает мессенджеры и Quark. Только когда телефон " +
                            "разблокирован, и тратит лимит модели.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
                Switch(
                    checked = business.deepPass,
                    onCheckedChange = { vm.setScenarioDeepPass(business.id, it) },
                )
            }
            Button(
                onClick = { vm.runScenarioNow(business.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            ) {
                Text("Запустить обход сейчас")
            }
            TextButton(onClick = { showWatchApps = true }) {
                Text("Приложения, чьи уведомления читать")
            }
            val monitored = remember(vm.settings.monitorPackages) { vm.monitoredPackages() }
            val installed = remember { InstalledApps.all(context) }
            Text(
                text = monitored.map { pkg ->
                    installed.firstOrNull { it.packageName == pkg }?.label ?: pkg
                }.sorted().joinToString(", ").ifBlank { "Ничего не выбрано." },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(start = 8.dp),
            )
            business.lastRunAt?.let { ranAt ->
                Text(
                    text = "Последний раз: ${Scenario.formatTime(ranAt)}" +
                        (business.lastResult.takeIf { it.isNotBlank() }
                            ?.let { " · ${it.take(120)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.padding(start = 8.dp, top = 4.dp),
                )
            }

            if (showWatchApps) {
                var selected by remember { mutableStateOf(vm.monitoredPackages()) }
                val applications = remember {
                    InstalledApps.all(context).sortedBy { it.label.lowercase(Locale.ROOT) }
                }
                AlertDialog(
                    onDismissRequest = { showWatchApps = false },
                    title = { Text("Чьи уведомления читать") },
                    text = {
                        Column(
                            modifier = Modifier
                                .heightIn(max = 420.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            applications.forEach { app ->
                                val checked = app.packageName in selected
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selected = if (checked) {
                                                selected - app.packageName
                                            } else {
                                                selected + app.packageName
                                            }
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = checked, onCheckedChange = null)
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(start = 8.dp),
                                    )
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                vm.setMonitorPackages(selected)
                                showWatchApps = false
                            },
                        ) {
                            Text("Готово")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showWatchApps = false }) { Text("Отмена") }
                    },
                )
            }
        }

        Spacer(Modifier.height(32.dp))
    }
}
