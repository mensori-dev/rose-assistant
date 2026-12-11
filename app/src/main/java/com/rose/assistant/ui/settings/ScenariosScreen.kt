package com.rose.assistant.ui.settings

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rose.assistant.RoseViewModel
import com.rose.assistant.automation.InstalledApps
import com.rose.assistant.automation.Scenario
import com.rose.assistant.automation.ScenarioSchedule
import com.rose.assistant.ui.components.EmptyState
import com.rose.assistant.ui.components.Pill
import com.rose.assistant.ui.components.PrimaryButton
import com.rose.assistant.ui.components.RowDivider
import com.rose.assistant.ui.components.RowItem
import com.rose.assistant.ui.components.Screen
import com.rose.assistant.ui.components.SectionCard
import com.rose.assistant.ui.components.SectionLabel
import com.rose.assistant.ui.components.SwitchRow
import java.util.Locale

/**
 * Сценарии: один экран, одна карточка обхода, расписание пилюлями.
 * Раньше здесь была свалка подписей, тумблеров и чипов вперемешку.
 */
@Composable
fun ScenariosScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    var showWatchApps by remember { mutableStateOf(false) }
    val scenarios = remember(vm.scenarioRevision) { vm.scenarios() }
    val business = scenarios.firstOrNull { it.type == "inbox" } ?: scenarios.firstOrNull()
    val others = scenarios.filter { it.id != business?.id }
    val monitored = remember(vm.scenarioRevision) { vm.monitoredPackages() }
    val installed = remember { InstalledApps.all(context) }

    Screen(title = "Сценарии", onBack = onBack) {
        if (business == null) {
            EmptyState(text = "Сценариев пока нет. Обход появится, когда его включишь.")
        } else {
            SectionLabel("Деловой обход")
            SectionCard {
                SwitchRow(
                    title = business.name,
                    caption = "${business.intervalLabel()}, ${business.windowLabel()}",
                    checked = business.enabled,
                    onChange = { vm.setScenarioEnabled(business.id, it) },
                    icon = Icons.Filled.Autorenew,
                )
                RowDivider()
                SwitchRow(
                    title = "Полный проход по экрану",
                    caption = "Мессенджеры и браузер, только на разблокированном",
                    checked = business.deepPass,
                    onChange = { vm.setScenarioDeepPass(business.id, it) },
                    icon = Icons.Filled.Visibility,
                )
                RowDivider()
                RowItem(
                    title = "Что читать",
                    caption = monitored.map { pkg ->
                        installed.firstOrNull { it.packageName == pkg }?.label ?: pkg
                    }.filterNot { it.contains('.') }.distinct()
                        .sorted().joinToString(", ").ifBlank { "Ничего не выбрано" },
                    icon = Icons.Filled.Notifications,
                    onClick = { showWatchApps = true },
                )
                business.lastRunAt?.let { ranAt ->
                    RowDivider()
                    RowItem(
                        title = "Последний проход",
                        caption = buildString {
                            append(Scenario.formatTime(ranAt))
                            business.lastResult.takeIf { it.isNotBlank() }?.let {
                                append(" · ")
                                append(it.take(120))
                            }
                        },
                        icon = Icons.Filled.Schedule,
                        showChevron = false,
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionLabel("Как часто")
            IntervalPicker(business) { minutes ->
                vm.setScenarioSchedule(
                    business.id,
                    minutes,
                    business.windowStart,
                    business.windowEnd,
                )
            }

            Spacer(Modifier.height(14.dp))
            SectionLabel("Окно дня")
            WindowEditor(business) { start, end ->
                vm.setScenarioSchedule(business.id, business.intervalMinutes, start, end)
            }
            Text(
                text = "Ночью обход не шумит. 00:00 и 24:00 это круглосуточно.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
            )

            Spacer(Modifier.height(20.dp))
            PrimaryButton(
                text = "Запустить обход сейчас",
                onClick = { vm.runScenarioNow(business.id) },
            )

            if (others.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                SectionLabel("Ещё сценарии")
                SectionCard {
                    others.forEachIndexed { index, scenario ->
                        if (index > 0) RowDivider()
                        SwitchRow(
                            title = scenario.name,
                            caption = scenario.steps.take(2).joinToString(" → ") {
                                it.kind
                            }.ifBlank { scenario.type },
                            checked = scenario.enabled,
                            onChange = { vm.setScenarioEnabled(scenario.id, it) },
                        )
                    }
                }
            }
        }

        if (showWatchApps) {
            WatchAppsDialog(
                selected = monitored,
                onDismiss = { showWatchApps = false },
                onSave = { picked ->
                    vm.setMonitorPackages(picked)
                    showWatchApps = false
                },
            )
        }
    }
}

@Composable
private fun IntervalPicker(current: Scenario, onPick: (Int) -> Unit) {
    val options = listOf(15, 30, 60, 120, 180)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { minutes ->
            val label = if (minutes % 60 == 0) "${minutes / 60} ч" else "$minutes мин"
            Pill(
                text = label,
                selected = current.intervalMinutes == minutes,
                onClick = { onPick(minutes) },
            )
        }
    }
}

@Composable
private fun WindowEditor(current: Scenario, onSave: (Int, Int) -> Unit) {
    var start by remember(current.id, current.windowStart) {
        mutableStateOf(Scenario.formatMinutes(current.windowStart))
    }
    var end by remember(current.id, current.windowEnd) {
        mutableStateOf(Scenario.formatMinutes(current.windowEnd))
    }
    SectionCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WindowField(
                value = start,
                label = "с",
                onChange = { start = it },
                onApply = { applyWindow(start, end, onSave) },
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            WindowField(
                value = end,
                label = "до",
                onChange = { end = it },
                onApply = { applyWindow(start, end, onSave) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private fun applyWindow(start: String, end: String, onSave: (Int, Int) -> Unit) {
    val from = ScenarioSchedule.parseClock(start) ?: return
    val to = ScenarioSchedule.parseClock(end) ?: return
    onSave(from, to)
}

@Composable
private fun WindowField(
    value: String,
    label: String,
    onChange: (String) -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color(0xFF17171B),
            unfocusedContainerColor = Color(0xFF17171B),
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
            focusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            cursorColor = MaterialTheme.colorScheme.onSurface,
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier,
    )
    TextButton(
        onClick = onApply,
        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) { Text("Ок") }
}

@Composable
private fun WatchAppsDialog(
    selected: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit,
) {
    val context = LocalContext.current
    var picked by remember { mutableStateOf(selected) }
    val applications = remember {
        InstalledApps.all(context).sortedBy { it.label.lowercase(Locale.ROOT) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Чьи уведомления читать") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                applications.forEach { app ->
                    val checked = app.packageName in picked
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                picked = if (checked) {
                                    picked - app.packageName
                                } else {
                                    picked + app.packageName
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Text(
                            text = app.label,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(picked) }) { Text("Готово") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}
