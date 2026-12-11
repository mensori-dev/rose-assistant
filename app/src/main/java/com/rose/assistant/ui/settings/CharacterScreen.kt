package com.rose.assistant.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import com.rose.assistant.ui.components.GhostButton
import com.rose.assistant.ui.components.PrimaryButton
import com.rose.assistant.ui.components.SectionCard
import com.rose.assistant.ui.components.SwitchRow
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
        Text(
            text = "Кто такая Rose: как она говорит, что считает важным, чего не делает.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )

        SectionCard {
            SwitchRow(
                title = "Приветствие и вечерний вопрос",
                caption = "Здоровается, спрашивает, как прошёл день, замечает молчание",
                checked = settings.ritualsEnabled,
                onChange = vm::setRitualsEnabled,
            )
        }

        SectionTitle("Кто такая Rose")
        OutlinedTextField(
            value = personality,
            onValueChange = {
                personality = it
                saved = false
            },
            minLines = 6,
            maxLines = 14,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        PrimaryButton(
            text = "Сохранить",
            onClick = {
                vm.saveSettings(settings.copy(personality = personality))
                saved = true
            },
            modifier = Modifier.padding(top = 12.dp),
        )
        if (saved) {
            Text(
                text = "Сохранено.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
            )
        }

        GhostButton(
            text = "Вернуть живой голос Rose",
            onClick = {
                personality = com.rose.assistant.data.DEFAULT_PERSONALITY
                vm.saveSettings(settings.copy(personality = personality))
                saved = true
            },
        )
        Text(
            text = "Если характер снова стал сухим или шаблонным, эта кнопка вернёт " +
                "живой тон. Твои ручные правки при этом заменятся.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.padding(start = 4.dp, top = 6.dp),
        )

        SectionTitle("Знания о хозяине")
        Text(
            text = "Прайс, стиль общения и правила лежат в файле knowledge/owner.md. " +
                "Правка на компьютере, потом кнопка: пересобирать приложение не нужно. " +
                "Знания подклеиваются к каждому ответу, но в лог и в голос не попадают.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        Text(
            text = "Сейчас у Rose ${settings.knowledge.trim().length} знаков о тебе.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
        )

        PrimaryButton(
            text = if (updating) "Тяну из GitHub…" else "Обновить из GitHub",
            enabled = !updating,
            onClick = {
                updating = true
                knowledgeNote = null
                scope.launch {
                    knowledgeNote = runCatching { vm.pullKnowledge() }
                        .getOrElse { it.message ?: "Не получилось обновить знания." }
                    updating = false
                }
            },
        )

        GhostButton(
            text = "Встроенные знания",
            onClick = {
                vm.saveSettings(settings.copy(knowledge = ""))
                knowledgeNote = "Вернула встроенные знания: " +
                    "${vm.settings.knowledge.trim().length} знаков."
            },
        )

        if (knowledgeNote != null) {
            Text(
                text = knowledgeNote.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
            )
        }

        Spacer(Modifier.height(32.dp))
    }
}
