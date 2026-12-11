package com.rose.assistant.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Memory
import com.rose.assistant.RoseViewModel
import com.rose.assistant.ui.components.GhostButton
import com.rose.assistant.ui.components.PrimaryButton
import com.rose.assistant.ui.components.RowDivider
import com.rose.assistant.ui.components.RowItem
import com.rose.assistant.ui.components.SectionCard
import com.rose.assistant.ui.components.SwitchRow

@Composable
fun MemoryScreen(vm: RoseViewModel, onBack: () -> Unit) {
    var memoryDraft by remember { mutableStateOf("") }

    SectionScaffold(title = "Память", onBack = onBack) {
        SectionTitle("Память")

        Text(
            text = "Факты, которые Rose помнит между сессиями. Она подмешивает их " +
                "в ответы, но не пересказывает без вопроса.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )
        val facts = remember(vm.memoryRevision) { vm.memoryFacts() }

        SectionTitle("Запоминание")
        SectionCard {
            SwitchRow(
                title = "Запоминать самой",
                caption = "Имя, семья, работа, привычки, планы. Пароли и коды не запоминает",
                checked = vm.settings.autoMemory,
                onChange = vm::setAutoMemory,
                icon = Icons.Filled.Memory,
            )
        }

        SectionTitle("Факты")
        if (facts.isEmpty()) {
            SectionCard {
                Text(
                    text = "Пока пусто. Появится само или добавь вручную ниже.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                )
            }
        } else {
            SectionCard {
                facts.forEachIndexed { index, fact ->
                    if (index > 0) RowDivider()
                    RowItem(
                        title = fact,
                        showChevron = false,
                        trailing = {
                            TextButton(
                                onClick = { vm.removeMemoryFact(fact) },
                                colors = androidx.compose.material3.ButtonDefaults
                                    .textButtonColors(
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                            ) { Text("×") }
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = memoryDraft,
            onValueChange = { memoryDraft = it },
            label = { Text("Новый факт") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        GhostButton(
            text = "Запомнить",
            onClick = {
                if (memoryDraft.isNotBlank()) {
                    vm.addMemoryFact(memoryDraft)
                    memoryDraft = ""
                }
            },
        )
        if (facts.isNotEmpty()) {
            GhostButton(text = "Очистить память", onClick = vm::clearMemory)
        }

        SectionTitle("GitHub")
        var repoDraft by remember(vm.settings.memoryRepo) {
            mutableStateOf(vm.settings.memoryRepo)
        }
        SectionCard {
            SwitchRow(
                title = "Хранить память в GitHub",
                caption = "Только приватный репозиторий",
                checked = vm.settings.memorySync,
                onChange = vm::setMemorySyncEnabled,
                icon = Icons.Filled.Cloud,
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = repoDraft,
            onValueChange = { repoDraft = it },
            label = { Text("Репозиторий, owner/name") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        PrimaryButton(
            text = if (vm.memorySyncBusy) "Синхронизирую…" else "Синхронизировать сейчас",
            enabled = !vm.memorySyncBusy,
            onClick = vm::syncMemoryNow,
        )
        Text(
            text = "Пароли, коды и токены туда не пишутся. Нужен токен GitHub из " +
                "раздела «Код на телефоне». Репозиторий сохраняется той же кнопкой.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        )
        Spacer(Modifier.height(8.dp))
        GhostButton(text = "Сохранить репозиторий", onClick = { vm.setMemoryRepo(repoDraft) })
        if (vm.memorySyncStatus.isNotBlank()) {
            Text(
                text = vm.memorySyncStatus,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
            )
        }

        SectionTitle("Дневник")
        Text(
            text = "Короткие итоги прошлых дней. По ним Rose вспоминает, что вы " +
                "обсуждали вчера, и не путает это с сегодняшним.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        )
        val episodes = remember(vm.episodeRevision) { vm.episodes() }
        episodes.take(10).forEach { episode ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
            ) {
                Text(
                    text = com.rose.assistant.data.memory.MemoryContext.dayLabel(episode.day),
                    style = MaterialTheme.typography.bodySmall,
                    color = com.rose.assistant.ui.theme.RoseBlood,
                )
                Text(
                    text = episode.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        if (episodes.isEmpty()) {
            Text(
                text = "Пока пусто. Дневник соберётся после первого дня переписки.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
            )
        } else {
            TextButton(onClick = vm::clearEpisodes) { Text("Очистить дневник") }
        }

        Spacer(Modifier.height(32.dp))
    }
}
