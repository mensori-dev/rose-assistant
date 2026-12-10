package com.rose.assistant.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.rose.assistant.RoseViewModel
import kotlinx.coroutines.launch

@Composable
fun CharacterScreen(vm: RoseViewModel, onBack: () -> Unit) {
    val settings = vm.settings
    var personality by remember { mutableStateOf(settings.personality) }
    var saved by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var updating by remember { mutableStateOf(false) }
    var knowledgeNote by remember { mutableStateOf<String?>(null) }

    SectionScaffold(title = "Характер", onBack = onBack) {
        SectionTitle("Характер")

        Text(
            text = "Кто такая Rose: как она говорит, что считает важным, чего не делает.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        )

        SwitchLine(
            label = "Утреннее приветствие и вечерний вопрос",
            checked = settings.ritualsEnabled,
            onChange = vm::setRitualsEnabled,
        )
        Text(
            text = "Она сама здоровается в чате, спрашивает, как прошёл день, " +
                "и замечает, если ты пропал на несколько дней. Без уведомлений.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 8.dp),
        )

        OutlinedTextField(
            value = personality,
            onValueChange = {
                personality = it
                saved = false
            },
            label = { Text("Кто такая Rose") },
            minLines = 6,
            maxLines = 14,
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = {
                vm.saveSettings(settings.copy(personality = personality))
                saved = true
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp),
        ) {
            Text("Сохранить")
        }

        if (saved) {
            Text(
                text = "Сохранено.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFE94560),
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        OutlinedButton(
            onClick = {
                personality = com.rose.assistant.data.DEFAULT_PERSONALITY
                vm.saveSettings(settings.copy(personality = personality))
                saved = true
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            Text("Вернуть живой голос Rose")
        }
        Text(
            text = "Если характер снова стал сухим или шаблонным, эта кнопка вернёт " +
                "живой тон. Твои ручные правки при этом заменятся.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 8.dp, top = 6.dp),
        )

        SectionTitle("Знания о хозяине")

        Text(
            text = "Прайс, стиль общения и правила лежат в файле knowledge/owner.md. " +
                "Правка на компьютере, потом кнопка: пересобирать приложение не нужно. " +
                "Знания подклеиваются к каждому ответу, но в лог и в голос не попадают.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        )

        Text(
            text = "Сейчас у Rose ${settings.knowledge.trim().length} знаков о тебе.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 8.dp, bottom = 10.dp),
        )

        Button(
            onClick = {
                updating = true
                knowledgeNote = null
                scope.launch {
                    knowledgeNote = runCatching { vm.pullKnowledge() }
                        .getOrElse { it.message ?: "Не получилось обновить знания." }
                    updating = false
                }
            },
            enabled = !updating,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (updating) "Тяну из GitHub…" else "Обновить из GitHub")
        }

        OutlinedButton(
            onClick = {
                vm.saveSettings(settings.copy(knowledge = ""))
                knowledgeNote = "Вернула встроенные знания: " +
                    "${vm.settings.knowledge.trim().length} знаков."
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            Text("Встроенные знания")
        }

        if (knowledgeNote != null) {
            Text(
                text = knowledgeNote.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp),
            )
        }

        Spacer(Modifier.height(32.dp))
    }
}
